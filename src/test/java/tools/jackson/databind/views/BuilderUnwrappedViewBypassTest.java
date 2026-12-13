package tools.jackson.databind.views;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.annotation.JsonView;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.annotation.JsonPOJOBuilder;
import tools.jackson.databind.testutil.DatabindTestUtil;

import static org.junit.jupiter.api.Assertions.*;

/**
 * [databind#5969] / [databind#5971] (BuilderBasedDeserializer unwrapped path):
 * @JsonView bypass for regular (non-creator) and creator properties handled by
 * {@code BuilderBasedDeserializer.deserializeUsingPropertyBasedWithUnwrapped()}.
 *
 * Builder-based counterpart of {@link UnwrappedPojoViewBypassTest}: an
 * {@code @JsonUnwrapped} builder member combined with a property-based builder
 * creator routes deserialization through a path that must honor the active view
 * for both the creator-property ([databind#5971]) and the regular-property
 * buffering ([databind#5969]) branches.
 */
public class BuilderUnwrappedViewBypassTest extends DatabindTestUtil
{
    static class PublicView {}
    static class AdminView extends PublicView {}

    public static class Address {
        @JsonView(PublicView.class)
        public String city;
    }

    @JsonDeserialize(builder = User.Builder.class)
    public static class User {
        public final String name;
        public final String secret;
        public final String password;
        public final Address address;

        User(Builder b) {
            name = b.name;
            secret = b.secret;
            password = b.password;
            address = b.address;
        }

        @JsonPOJOBuilder(withPrefix = "")
        public static class Builder {
            final String name;
            final String secret;
            String password;
            Address address;

            @JsonCreator
            public Builder(@JsonProperty("name") @JsonView(PublicView.class) String n,
                    @JsonProperty("secret") @JsonView(AdminView.class) String s) {
                name = n;
                secret = s;
            }

            @JsonView(AdminView.class)
            public Builder password(String p) { password = p; return this; }

            @JsonView(PublicView.class)
            @JsonUnwrapped
            public Builder address(Address a) { address = a; return this; }

            public User build() { return new User(this); }
        }
    }

    private final ObjectMapper MAPPER = newJsonMapper();

    // Negative control: AdminView populates everything.
    @Test
    public void testAdminView_negativeControl() throws Exception {
        User u = MAPPER.readerWithView(AdminView.class)
                .forType(User.class)
                .readValue("{\"name\":\"alice\",\"password\":\"pw\",\"city\":\"NY\",\"secret\":\"sssh\"}");
        assertEquals("alice", u.name);
        assertEquals("sssh", u.secret);
        assertEquals("pw", u.password);
        assertNotNull(u.address);
        assertEquals("NY", u.address.city);
    }

    // Under PublicView the @JsonView(AdminView) builder property "password" must
    // not be populated via the regular-property buffering branch ([databind#5969]).
    @Test
    public void testRegularPropertyHonorsViewInUnwrappedPath() throws Exception {
        User u = MAPPER.readerWithView(PublicView.class)
                .forType(User.class)
                .readValue("{\"name\":\"alice\",\"password\":\"BYPASS\",\"city\":\"NY\"}");

        assertEquals("alice", u.name);
        assertNotNull(u.address);
        assertEquals("NY", u.address.city);
        assertNull(u.password,
                "[databind#5969] @JsonView(AdminView) builder property was populated in PublicView " +
                "via the unwrapped property-based-creator path. password = " + u.password);
    }

    // Under PublicView the @JsonView(AdminView) builder creator parameter "secret"
    // must not be populated via the creator-property branch ([databind#5971]).
    @Test
    public void testCreatorPropertyHonorsViewInUnwrappedPath() throws Exception {
        User u = MAPPER.readerWithView(PublicView.class)
                .forType(User.class)
                .readValue("{\"name\":\"alice\",\"secret\":\"BYPASS\",\"city\":\"NY\"}");

        assertEquals("alice", u.name);
        assertNotNull(u.address);
        assertEquals("NY", u.address.city);
        assertNull(u.secret,
                "[databind#5971] @JsonView(AdminView) builder creator parameter was populated in " +
                "PublicView via the unwrapped property-based-creator path. secret = " + u.secret);
    }
}
