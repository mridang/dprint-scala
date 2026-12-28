package org.teavm.classlib.java.nio.file;

public final class TPaths {
  private TPaths() {}

  public static TPath get(String first, String[] more) {
    StringBuilder path = new StringBuilder(first);
    for (String part : more) {
      path.append('/').append(part);
    }
    return new TPath(path.toString());
  }
}
