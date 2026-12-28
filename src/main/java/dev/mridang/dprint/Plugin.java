package dev.mridang.dprint;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import metaconfig.Configured;
import org.scalafmt.Scalafmt$;
import org.scalafmt.config.ScalafmtConfig;
import org.scalafmt.config.ScalafmtConfig$;
import org.teavm.interop.Address;
import org.teavm.interop.Export;
import scala.Option;

/**
 * dprint Wasm plugin, schema version 4. Wasm is single threaded, so the state is static. Each
 * configuration holds the scalafmt settings that its {@code scalafmtConf} string parses to.
 */
public final class Plugin {
  /** The HOCON that a configuration without {@code scalafmtConf} uses. */
  private static final String DEFAULT_CONF = "version = 3.11.5\nrunner.dialect = scala213";

  private static final Pattern CONF =
      Pattern.compile("\"scalafmtConf\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
  private static final Map<Integer, ScalafmtConfig> CONFIGS = new HashMap<>();
  private static final Map<Integer, String> ERRORS = new HashMap<>();
  private static byte[] shared = new byte[0];
  private static byte[] formatted = new byte[0];
  private static byte[] errorText = new byte[0];
  private static String path = "stdin.scala";

  private Plugin() {}

  /**
   * Entry point required by TeaVM; dprint calls the exported functions instead.
   *
   * @param args unused
   */
  public static void main(String[] args) {}

  private static int put(byte[] bytes) {
    shared = bytes;
    return bytes.length;
  }

  private static int put(String text) {
    return put(text.getBytes(StandardCharsets.UTF_8));
  }

  private static String text() {
    return new String(shared, StandardCharsets.UTF_8);
  }

  /**
   * Reverses the JSON string escapes that dprint applies to the configuration.
   *
   * @param encoded the escaped text, without its quotes
   * @return the text
   */
  private static String unescape(String encoded) {
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < encoded.length(); i++) {
      char c = encoded.charAt(i);
      if (c != '\\') {
        out.append(c);
        continue;
      }
      c = encoded.charAt(++i);
      if (c == 'n') {
        out.append('\n');
      } else if (c == 't') {
        out.append('\t');
      } else if (c == 'r') {
        out.append('\r');
      } else if (c == 'u') {
        out.append((char) Integer.parseInt(encoded.substring(i + 1, i + 5), 16));
        i += 4;
      } else {
        out.append(c);
      }
    }
    return out.toString();
  }

  private static String escape(String text) {
    return text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
  }

  /**
   * Exported to dprint as {@code dprint_plugin_version_4}.
   *
   * @return the result
   */
  @Export(name = "dprint_plugin_version_4")
  public static int dprintPluginVersion4() {
    return 4;
  }

  /**
   * Exported to dprint as {@code get_shared_bytes_ptr}.
   *
   * @return the result
   */
  @Export(name = "get_shared_bytes_ptr")
  public static int getSharedBytesPtr() {
    return Address.ofData(shared).toInt();
  }

  /**
   * Exported to dprint as {@code clear_shared_bytes}.
   *
   * @param size the size argument
   * @return the result
   */
  @Export(name = "clear_shared_bytes")
  public static int clearSharedBytes(int size) {
    shared = new byte[size];
    return getSharedBytesPtr();
  }

  /**
   * Exported to dprint as {@code get_plugin_info}.
   *
   * @return the result
   */
  @Export(name = "get_plugin_info")
  public static int getPluginInfo() {
    return put(
        "{\"name\":\"dprint-plugin-scala\",\"version\":\""
            + PluginVersion.VERSION
            + "\",\"configKey\":\"scala\","
            + "\"helpUrl\":\"https://github.com/mridang/dprint-scala\","
            + "\"configSchemaUrl\":\"\",\"supportsRangeFormatting\":false}");
  }

  /**
   * Exported to dprint as {@code get_license_text}.
   *
   * @return the result
   */
  @Export(name = "get_license_text")
  public static int getLicenseText() {
    return put("Apache License 2.0. Includes scalafmt, scalameta and parts of the Scala library.");
  }

  /**
   * Exported to dprint as {@code register_config}. The configuration is the HOCON text of its
   * {@code scalafmtConf} string, which is parsed here once.
   *
   * @param id the id argument
   */
  @Export(name = "register_config")
  public static void registerConfig(int id) {
    ERRORS.remove(id);
    CONFIGS.remove(id);
    Matcher conf = CONF.matcher(text());
    String hocon = conf.find() ? unescape(conf.group(1)) : DEFAULT_CONF;
    try {
      Configured<ScalafmtConfig> parsed =
          ScalafmtConfig$.MODULE$.fromHoconString(
              hocon, ScalafmtConfig$.MODULE$.uncheckedDefault(), Option.<String>empty());
      if (parsed.isOk()) {
        CONFIGS.put(id, parsed.get());
      } else {
        ERRORS.put(id, parsed.toString());
      }
    } catch (Throwable e) {
      ERRORS.put(id, String.valueOf(e));
    }
  }

  /**
   * Exported to dprint as {@code release_config}.
   *
   * @param id the id argument
   */
  @Export(name = "release_config")
  public static void releaseConfig(int id) {
    CONFIGS.remove(id);
    ERRORS.remove(id);
  }

  /**
   * Exported to dprint as {@code get_config_diagnostics}.
   *
   * @param id the id argument
   * @return the result
   */
  @Export(name = "get_config_diagnostics")
  public static int getConfigDiagnostics(int id) {
    String error = ERRORS.get(id);
    return put(
        error == null
            ? "[]"
            : "[{\"propertyName\":\"scalafmtConf\",\"message\":\"" + escape(error) + "\"}]");
  }

  /**
   * Exported to dprint as {@code get_resolved_config}. The resolved settings are not reported.
   *
   * @param id the id argument
   * @return the result
   */
  @Export(name = "get_resolved_config")
  public static int getResolvedConfig(int id) {
    return put("{}");
  }

  /**
   * Exported to dprint as {@code get_config_file_matching}.
   *
   * @param id the id argument
   * @return the result
   */
  @Export(name = "get_config_file_matching")
  public static int getConfigFileMatching(int id) {
    return put("{\"fileExtensions\":[\"scala\",\"sbt\",\"sc\"],\"fileNames\":[]}");
  }

  /** Exported to dprint as {@code set_override_config}. */
  @Export(name = "set_override_config")
  public static void setOverrideConfig() {}

  /** Exported to dprint as {@code set_file_path}. */
  @Export(name = "set_file_path")
  public static void setFilePath() {
    path = text();
  }

  /**
   * Exported to dprint as {@code format}. Returns 0 when the source is unchanged, 1 when it was
   * formatted and 2 when scalafmt rejected it, in which case the error text is kept.
   *
   * @param id the id argument
   * @return the result
   */
  @Export(name = "format")
  public static int format(int id) {
    String source = text();
    try {
      ScalafmtConfig config = CONFIGS.get(id);
      if (config == null) {
        errorText = String.valueOf(ERRORS.get(id)).getBytes(StandardCharsets.UTF_8);
        return 2;
      }
      String result =
          Scalafmt$.MODULE$
              .format(source, config, Scalafmt$.MODULE$.format$default$3(), path)
              .get();
      if (result.equals(source)) {
        return 0;
      }
      formatted = result.getBytes(StandardCharsets.UTF_8);
      return 1;
    } catch (Throwable e) {
      errorText = String.valueOf(e).getBytes(StandardCharsets.UTF_8);
      return 2;
    }
  }

  /**
   * Exported to dprint as {@code get_formatted_text}.
   *
   * @return the result
   */
  @Export(name = "get_formatted_text")
  public static int getFormattedText() {
    return put(formatted);
  }

  /**
   * Exported to dprint as {@code get_error_text}.
   *
   * @return the result
   */
  @Export(name = "get_error_text")
  public static int getErrorText() {
    return put(errorText);
  }
}
