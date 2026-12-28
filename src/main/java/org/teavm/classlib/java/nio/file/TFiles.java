package org.teavm.classlib.java.nio.file;

/** The module reads no files. Only error positions in a config would ask for one. */
public final class TFiles {
  private TFiles() {}

  public static byte[] readAllBytes(TPath path) throws java.io.IOException {
    throw new java.io.IOException("cannot read " + path);
  }
}
