package org.teavm.classlib.java.nio.file;

import java.util.ArrayList;
import java.util.List;

/** Just enough of a Unix path for scalafmt's per-file overrides. */
public class TPath {
  private final String path;

  public TPath(String path) {
    this.path = path;
  }

  private List<String> names() {
    List<String> names = new ArrayList<>();
    for (String part : path.split("/")) {
      if (!part.isEmpty()) {
        names.add(part);
      }
    }
    return names;
  }

  public java.io.File toFile() {
    return new java.io.File(path);
  }

  public TPath toAbsolutePath() {
    return isAbsolute() ? this : new TPath("/" + path);
  }

  public boolean isAbsolute() {
    return path.startsWith("/");
  }

  public int getNameCount() {
    return names().size();
  }

  public TPath getName(int i) {
    return new TPath(names().get(i));
  }

  public TPath getParent() {
    int slash = path.lastIndexOf('/');
    return slash < 0 ? null : new TPath(slash == 0 ? "/" : path.substring(0, slash));
  }

  public TPath getFileName() {
    return new TPath(path.substring(path.lastIndexOf('/') + 1));
  }

  public TPath resolve(String other) {
    return new TPath(path + "/" + other);
  }

  public TPath resolve(TPath other) {
    return other.isAbsolute() ? other : resolve(other.path);
  }

  @Override
  public String toString() {
    return path;
  }
}
