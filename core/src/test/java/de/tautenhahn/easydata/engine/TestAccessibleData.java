package de.tautenhahn.easydata.engine;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

import de.tautenhahn.easydata.DataTestHelper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

/**
 * Some unit tests for accessing data elements. Note that this class misses several tests which could be
 * written as exercise.
 *
 * @author TT
 */
class TestAccessibleData {

    private static AccessibleData systemUnderTest;

    /**
     * Provides some data to create documents with.
     *
     * @throws IOException in case of streaming problems
     */
    @BeforeAll
    static void provideData() throws IOException {
        systemUnderTest = DataTestHelper.getData("/data.json");
    }

    /**
     * Assert that values can be addressed and sorted properly.
     */
    @Test
    void sort() {
        Collection<Object> result = systemUnderTest.getCollection("Hobbys", ListMode.DEFAULT);
        result = systemUnderTest.sort(result, null, true);

        assertThat(result).containsExactly("Feuerschlucken", "Schlafen", "Tanzen");
        result = systemUnderTest.getCollection("Hobbys", ListMode.KEYS);
        result = systemUnderTest.sort(result, null, false);
        assertThat(result).containsExactly("2", "1", "0");
    }

    /**
     * Assert that bean attributes can be accessed.
     */
    @Test
    void bean() {
        Map<String, Calendar> bean = Map.of("bean", Calendar.getInstance());
        AccessibleData byBean = AccessibleData.byBean(bean);
        assertThat(byBean.getCollection("bean", ListMode.KEYS)).contains("timeZone");
        assertThat(byBean.getString("bean.timeZone")).isNotEmpty();
    }

    /**
     * Asserts that the size of collections can be obtained. Because all data is treated as String, the size
     * comes as String as well.
     */
    @Test
    void size() {
        assertThat(systemUnderTest.getString("SIZE(Hobbys)")).isEqualTo("3");
        assertThat(systemUnderTest.getString("SIZE{Hobbys}")).isEqualTo("3");
    }

    @Test
    void returnArrayAsCollection() {
        AccessibleData data = AccessibleData.byBean(Map.of("array", new String[]{"a", "b", "c"}));
        assertThat(data.getCollection("array", ListMode.DEFAULT)).containsExactly("a", "b", "c");
        assertThat(data.getCollection("array", ListMode.KEYS)).containsExactly("0", "1", "2");
    }

    @Test
    void returnPrimitiveArrayAsCollection() {
        AccessibleData data = AccessibleData.byBean(Map.of("primitives", new int[]{1, 2, 3}));
        assertThat(data.getCollection("primitives", ListMode.DEFAULT)).containsExactly(1, 2, 3);
        assertThat(data.getCollection("primitives", ListMode.KEYS)).containsExactly("0", "1", "2");
    }

    @Test
    void returnSetAsCollection() {
        AccessibleData data = AccessibleData.byBean(Map.of("set", new HashSet<>(List.of("a", "b", "c"))));
        assertThat(data.getCollection("set", ListMode.DEFAULT)).containsExactlyInAnyOrder("a", "b", "c");
        assertThatThrownBy(() -> data.getCollection("set", ListMode.KEYS)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("there are no keys in a set");
    }

    /**
     * Assert that path selecting wrong target type produces a comprehensive error message.
     */
    @Test
    void wrongTarget() {
        assertThatThrownBy(() -> systemUnderTest.getString("Hobbys")).isInstanceOf(ResolverException.class)
                .hasMessageContaining("expected String but Hobbys is of type java.util.ArrayList");
    }

    /**
     * Assert that path selecting wrong target type produces a comprehensive error message.
     */
    @Test
    void wrongTarget2() {
        systemUnderTest.clearValueReadMessages();
        assertThat(systemUnderTest.getCollection("Hobbys.0", ListMode.DEFAULT)).isEmpty();
        assertThat(systemUnderTest.getString(AccessibleData.VALUE_READ_MISSES)).isEqualTo("[cannot resolve 'to collection' because value of 'Hobbys.0' is a java.lang.String]");
    }

    /**
     * Assert that path selecting wrong target type produces a comprehensive error message.
     */
    @Test
    void attributeOfPrimitive() {
        systemUnderTest.clearValueReadMessages();
        assertThat(systemUnderTest.getString("Name.shortName")).isEqualTo("null");
        assertThat(systemUnderTest.getString(AccessibleData.VALUE_READ_MISSES)).isEqualTo("[cannot resolve 'shortName' because value of 'Name' is String]");
    }

    /**
     * Assert that overwriting an existing attribute can be done and un-defining it restores the original value.
     * Overwriting attributes is necessary to enable recursions.
     */
    @Test
    void duplicateDefinition() {
        String oldValue = systemUnderTest.getString("Name");
        systemUnderTest.define("Name", "Ludmilla");
        assertThat(systemUnderTest.getString("Name")).isEqualTo("Ludmilla");
        systemUnderTest.undefine("Name");
        assertThat(systemUnderTest.getString("Name")).isEqualTo(oldValue);
    }

    /**
     * Assert that getting attributes works with read-only objects.
     */
    @Test
    void accessReadOnlyContent() {
        assertThat(AccessibleData.byBean(new ExampleData()).get("value")).isEqualTo("egal");
    }

    /**
     * Assert that getting attributes works with read-only objects.
     */
    @Test
    void formatContent() {
        AccessibleData testee = AccessibleData.byBean(Map.of("date", Instant.EPOCH));
        testee.addFormatter((object, path) -> formatInstance(object));
        assertThat(testee.getString("date")).isEqualTo("1970-01-01 01:00:00");
    }

    private Object formatInstance(Object content) {
        return content instanceof Instant instant
                ? DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault()).format(instant)
                : content;
    }

    /**
     * Assert that String literals are just returned, not resolved.
     */
    @Test
    void literalsAreReturned() {
        AccessibleData testee = AccessibleData.byBean(Map.of("date", Instant.EPOCH));
        assertThat(testee.getString("\"date\"")).isEqualTo("date");
        assertThat(testee.getString("'date'")).isEqualTo("date");
        assertThat(testee.getString("#date#")).isEqualTo("date");
        assertThat(testee.get("true")).isEqualTo(Boolean.TRUE);
        assertThat(testee.get("5")).isEqualTo(5);
    }

    /**
     * Example for a class wich has a getter but no setter to match it.
     */
    public static class ExampleData { // NOPMD must be public for reflection
        /**
         * @return some value
         */
        public String getValue() { // NOPMD
            return "egal";
        }
    }
}
