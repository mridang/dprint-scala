package org.teavm.classlib.java.nio.file;

import java.util.regex.Pattern;

public class TFileSystem {
  public TPathMatcher getPathMatcher(String syntaxAndPattern) {
    int colon = syntaxAndPattern.indexOf(':');
    String syntax = syntaxAndPattern.substring(0, colon);
    String body = syntaxAndPattern.substring(colon + 1);
    Pattern pattern = Pattern.compile(syntax.equals("glob") ? regex(body) : body);
    return path -> pattern.matcher(path.toString()).matches();
  }

  private static String regex(String glob) {
    StringBuilder out = new StringBuilder();
    boolean group = false;
    for (int i = 0; i < glob.length(); i++) {
      char c = glob.charAt(i);
      if (c == '*') {
        if (i + 1 < glob.length() && glob.charAt(i + 1) == '*') {
          out.append(".*");
          i++;
        } else {
          out.append("[^/]*");
        }
      } else if (c == '?') {
        out.append("[^/]");
      } else if (c == '{') {
        group = true;
        out.append("(?:");
      } else if (c == '}') {
        group = false;
        out.append(')');
      } else if (c == ',' && group) {
        out.append('|');
      } else {
        if (".()+|^$\\".indexOf(c) >= 0) {
          out.append('\\');
        }
        out.append(c);
      }
    }
    return out.toString();
  }
}
