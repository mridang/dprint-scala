package dev.mridang.dprint;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.lang.reflect.Array;
import java.net.URL;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Map;
import java.util.Properties;

/**
 * Stand-ins for JDK methods that TeaVM lacks or that WebAssembly cannot run. The calls to them are
 * redirected by the TeaVM plugin {@code dev.mridang.teavm.Redirects}, which names each method by
 * its descriptor here.
 */
public final class Shim {
  private Shim() {}

  /**
   * Stand-in for {@code Class.getName}. TeaVM returns null for {@code String}, so the name is built
   * at run time.
   *
   * @param type the class
   * @return the binary name of the class
   */
  public static String className(Class<?> type) {
    if (type == String.class) {
      return "java.lang.".concat("String");
    }
    return type.getName();
  }

  /**
   * Stand-in for {@code Arrays.copyOfRange}, which TeaVM does not pad past the end of the array.
   *
   * @param array the array
   * @param from the first index
   * @param to the index after the last one
   * @return the copy
   */
  public static Object[] copyOfRange(Object[] array, int from, int to) {
    Object[] copy = (Object[]) Array.newInstance(array.getClass().getComponentType(), to - from);
    System.arraycopy(array, from, copy, 0, Math.min(to, array.length) - from);
    return copy;
  }

  /**
   * As {@link #copyOfRange(Object[], int, int)} for characters.
   *
   * @param array the array
   * @param from the first index
   * @param to the index after the last one
   * @return the copy
   */
  public static char[] copyOfRange(char[] array, int from, int to) {
    char[] copy = new char[to - from];
    System.arraycopy(array, from, copy, 0, Math.min(to, array.length) - from);
    return copy;
  }

  /**
   * As {@link #copyOfRange(Object[], int, int)} for integers.
   *
   * @param array the array
   * @param from the first index
   * @param to the index after the last one
   * @return the copy
   */
  public static int[] copyOfRange(int[] array, int from, int to) {
    int[] copy = new int[to - from];
    System.arraycopy(array, from, copy, 0, Math.min(to, array.length) - from);
    return copy;
  }

  /**
   * As {@link #copyOfRange(Object[], int, int)} for bytes.
   *
   * @param array the array
   * @param from the first index
   * @param to the index after the last one
   * @return the copy
   */
  public static byte[] copyOfRange(byte[] array, int from, int to) {
    byte[] copy = new byte[to - from];
    System.arraycopy(array, from, copy, 0, Math.min(to, array.length) - from);
    return copy;
  }

  /**
   * As {@link #copyOfRange(Object[], int, int)} for longs.
   *
   * @param array the array
   * @param from the first index
   * @param to the index after the last one
   * @return the copy
   */
  public static long[] copyOfRange(long[] array, int from, int to) {
    long[] copy = new long[to - from];
    System.arraycopy(array, from, copy, 0, Math.min(to, array.length) - from);
    return copy;
  }

  /**
   * Stand-in for {@code Properties.load(Reader)}, which TeaVM lacks. Properties files are not read,
   * because a plugin cannot read files.
   *
   * @param properties the properties
   * @param reader the reader
   * @throws IOException always
   */
  public static void loadProperties(Properties properties, Reader reader) throws IOException {
    throw new IOException(".properties files are not supported");
  }

  /**
   * Stand-in for {@code System.getenv()}. A plugin has no environment, so the map is empty.
   *
   * @return an empty map
   */
  public static Map<String, String> getenv() {
    return Collections.emptyMap();
  }

  /**
   * Stand-in for {@code ClassLoader.getResources}. A plugin has no resources to find.
   *
   * @param loader the class loader
   * @param name the resource name
   * @return an empty enumeration
   */
  public static Enumeration<URL> getResources(ClassLoader loader, String name) {
    return Collections.emptyEnumeration();
  }

  /**
   * Stand-in for {@code File.toPath}, which TeaVM lacks.
   *
   * @param file the file
   * @return the path of the file
   */
  public static Path toPath(File file) {
    return Paths.get(file.getPath());
  }

  /**
   * Stand-in for {@code Math.ceil}, which TeaVM imports from the host, and the host supplies none.
   *
   * @param value the value
   * @return the smallest integer that is not less than the value
   */
  public static double ceil(double value) {
    if (Double.isNaN(value) || value >= 4503599627370496.0 || value <= -4503599627370496.0) {
      return value;
    }
    double truncated = (long) value;
    return truncated < value ? truncated + 1 : truncated;
  }

  /**
   * Stand-in for {@code Math.sqrt}, which TeaVM imports from the host, and the host supplies none.
   *
   * @param value the value
   * @return the square root
   */
  public static double sqrt(double value) {
    if (value < 0) {
      return Double.NaN;
    }
    if (value == 0 || Double.isNaN(value) || Double.isInfinite(value)) {
      return value;
    }
    double root = Double.longBitsToDouble((Double.doubleToLongBits(value) >> 1) + (1023L << 51));
    for (int i = 0; i < 6; i++) {
      root = (root + value / root) / 2;
    }
    return root;
  }
}
