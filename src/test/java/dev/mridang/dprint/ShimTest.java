package dev.mridang.dprint;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.StringReader;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ShimTest {

  @ParameterizedTest
  @ValueSource(
      doubles = {0, 1, 1.5, -1.5, 0.1, -0.1, 1e300, -1e300, Double.NaN, Double.POSITIVE_INFINITY})
  void roundsUpAsMathCeilDoes(double value) {
    // Negative zero compares unequal to zero, and no caller distinguishes them.
    assertEquals(Math.ceil(value) + 0.0, Shim.ceil(value) + 0.0);
  }

  @ParameterizedTest
  @ValueSource(
      doubles = {0, 1, 1.5, -1.5, 0.1, -0.1, 1e300, -1e300, Double.NaN, Double.POSITIVE_INFINITY})
  void takesRootsAsMathSqrtDoes(double value) {
    // Negative zero compares unequal to zero, and no caller distinguishes them.
    double expected = Math.sqrt(value);
    if (Double.isNaN(expected)) {
      assertTrue(Double.isNaN(Shim.sqrt(value)));
    } else {
      assertEquals(expected, Shim.sqrt(value), Math.ulp(expected));
    }
  }

  @Test
  void copiesARangeThatRunsPastTheEndWithPadding() {
    assertArrayEquals(new int[] {2, 3, 0, 0}, Shim.copyOfRange(new int[] {1, 2, 3}, 1, 5));
    assertArrayEquals(new char[] {'b', 0}, Shim.copyOfRange(new char[] {'a', 'b'}, 1, 3));
    assertArrayEquals(new byte[] {2, 0}, Shim.copyOfRange(new byte[] {1, 2}, 1, 3));
    assertArrayEquals(new long[] {2L, 0L}, Shim.copyOfRange(new long[] {1L, 2L}, 1, 3));
    assertArrayEquals(new Object[] {"b", null}, Shim.copyOfRange(new Object[] {"a", "b"}, 1, 3));
  }

  @Test
  void namesStringsAsTheJdkDoes() {
    assertEquals("java.lang.String", Shim.className(String.class));
    assertEquals("dev.mridang.dprint.Shim", Shim.className(Shim.class));
  }

  @Test
  void refusesPropertiesFilesBecauseAPluginCannotReadThem() {
    assertThrows(
        IOException.class, () -> Shim.loadProperties(new Properties(), new StringReader("a=1")));
  }

  @Test
  void hasNoEnvironmentOrResources() {
    assertTrue(Shim.getenv().isEmpty());
    assertTrue(!Shim.getResources(ClassLoader.getSystemClassLoader(), "x").hasMoreElements());
  }
}
