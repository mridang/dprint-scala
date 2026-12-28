package org.teavm.classlib.java.nio.file;

public final class TFileSystems {
  private static final TFileSystem DEFAULT = new TFileSystem();

  private TFileSystems() {}

  public static TFileSystem getDefault() {
    return DEFAULT;
  }
}
