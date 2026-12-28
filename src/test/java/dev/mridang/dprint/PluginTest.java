package dev.mridang.dprint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dylibso.chicory.compiler.MachineFactoryCompiler;
import com.dylibso.chicory.runtime.Instance;
import com.dylibso.chicory.runtime.Memory;
import com.dylibso.chicory.wasm.Parser;
import com.dylibso.chicory.wasm.WasmModule;
import com.dylibso.chicory.wasm.types.ExportSection;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.scalafmt.Scalafmt$;
import org.scalafmt.config.ScalafmtConfig;
import org.scalafmt.config.ScalafmtConfig$;
import scala.Option;

class PluginTest {

  /** The configurations under test: the default, and one with options that change the output. */
  private static final String DEFAULT_CONF = "version = 3.11.5\nrunner.dialect = scala213";

  private static final String OPTIONS_CONF =
      "version = 3.11.5\n"
          + "maxColumn = 60\n"
          + "align.preset = more\n"
          + "rewrite.rules = [SortModifiers, RedundantBraces, PreferCurlyFors]\n"
          + "docstrings.style = SpaceAsterisk\n"
          + "runner.dialect = scala3\n";

  private static final String[] CONFS = {DEFAULT_CONF, OPTIONS_CONF};

  private static Instance instance;

  @BeforeAll
  static void load() throws IOException {
    WasmModule module = Parser.parse(new File(System.getProperty("plugin.wasm")));
    instance = Instance.builder(module).withMachineFactory(MachineFactoryCompiler::compile).build();
    for (int conf = 0; conf < CONFS.length; conf++) {
      send(pluginConfig(CONFS[conf]));
      instance.export("register_config").apply(conf + 1);
    }
  }

  /** The configuration that dprint sends for a {@code scalafmtConf} of the given HOCON. */
  private static String pluginConfig(String hocon) {
    String escaped = hocon.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    return "{\"plugin\":{\"scalafmtConf\":\"" + escaped + "\"},\"global\":{}}";
  }

  private static void send(String text) {
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    int pointer = (int) instance.export("clear_shared_bytes").apply(bytes.length)[0];
    instance.memory().write(pointer, bytes);
  }

  private static String read(long length) {
    int pointer = (int) instance.export("get_shared_bytes_ptr").apply()[0];
    Memory memory = instance.memory();
    return new String(memory.readBytes(pointer, (int) length), StandardCharsets.UTF_8);
  }

  /** Formats with the plugin and returns its result code: 0 unchanged, 1 formatted, 2 rejected. */
  private static long format(String path, int conf, String source) {
    send(path);
    instance.export("set_file_path").apply();
    send(source);
    return instance.export("format").apply(conf + 1)[0];
  }

  private static String formatted() {
    return read(instance.export("get_formatted_text").apply()[0]);
  }

  private static String errorText() {
    return read(instance.export("get_error_text").apply()[0]);
  }

  /** The released scalafmt, which the tests run in this JVM, formats the source. */
  private static String released(String path, String hocon, String source) {
    ScalafmtConfig config =
        ScalafmtConfig$.MODULE$
            .fromHoconString(
                hocon, ScalafmtConfig$.MODULE$.uncheckedDefault(), Option.<String>empty())
            .get();
    return Scalafmt$.MODULE$
        .format(source, config, Scalafmt$.MODULE$.format$default$3(), path)
        .get();
  }

  /** Checks that the plugin gives what scalafmt gives, or rejects what scalafmt rejects. */
  private static void assertMatchesScalafmt(String path, int conf, String source) {
    String expected;
    try {
      expected = released(path, CONFS[conf], source);
    } catch (Exception e) {
      assertEquals(
          2,
          format(path, conf, source),
          () -> "accepted by the plugin, rejected by scalafmt: " + e.getMessage() + "\n" + source);
      return;
    }
    long result = format(path, conf, source);
    if (expected.equals(source)) {
      assertEquals(0, result, () -> "changed by the plugin: " + formatted() + "\n" + source);
    } else {
      assertEquals(
          1,
          result,
          () -> "rejected by the plugin: " + errorText() + "\n" + source);
      assertEquals(expected, formatted(), () -> "input:\n" + source);
    }
  }

  /** The snippets of scalafmt's own tests: the inputs between the {@code <<<} and {@code >>>}. */
  private static List<String> snippets(Path file) throws IOException {
    String name = file.toString();
    if (name.endsWith(".source")) {
      return List.of(Files.readString(file));
    }
    List<String> snippets = new ArrayList<>();
    StringBuilder current = null;
    for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
      if (line.startsWith("<<<")) {
        current = new StringBuilder();
      } else if (line.equals(">>>") && current != null) {
        snippets.add(current.toString());
        current = null;
      } else if (current != null) {
        current.append(line).append('\n');
      }
    }
    return snippets;
  }

  static Stream<Arguments> scalafmtCases() throws IOException {
    Path root = Path.of(System.getProperty("scalafmt.cases"));
    List<Arguments> cases = new ArrayList<>();
    try (Stream<Path> files = Files.walk(root)) {
      for (Path file :
          files
              .filter(f -> f.toString().endsWith(".stat") || f.toString().endsWith(".source"))
              .sorted()
              .toList()) {
        for (int conf = 0; conf < CONFS.length; conf++) {
          cases.add(Arguments.of(root.relativize(file).toString(), conf));
        }
      }
    }
    return cases.stream();
  }

  @ParameterizedTest(name = "{0} with configuration {1}")
  @MethodSource("scalafmtCases")
  void formatsScalafmtsOwnCasesLikeScalafmt(String file, int conf) throws IOException {
    Path root = Path.of(System.getProperty("scalafmt.cases"));
    int index = 0;
    for (String snippet : snippets(root.resolve(file))) {
      assertMatchesScalafmt("A.scala", conf, snippet);
      index++;
    }
    assertTrue(index > 0 || Files.size(root.resolve(file)) == 0, file);
  }

  static Stream<Arguments> sources() {
    return Stream.of(
        Arguments.of("A.scala", ""),
        Arguments.of("A.scala", "// only a comment\n"),
        Arguments.of(
            "A.scala",
            "object   Main { def main(args:Array[String]):Unit={println(\"héllo 👋 日本\")} }\n"),
        Arguments.of("A.scala", "class A {\r\n  val   a = 1\r\n}\r\n"),
        Arguments.of("A.scala", "/** Doc   [a]. */\ndef f(a:Int)=a\n"),
        Arguments.of("A.scala", "import b.C\nimport a.B\nobject O { def f = B() }\n"),
        Arguments.of("A.sc", "#!/usr/bin/env scala\nval  a=1\nprintln( a )\n"),
        Arguments.of(
            "build.sbt", "lazy val  root = project.in( file(\".\") ).settings(name:=\"x\")\n"),
        Arguments.of("A.scala", "enum Color:\n  case Red,Green\n\ngiven  Ord[Int] with {}\n"),
        Arguments.of("A.scala", "val x = " + "(".repeat(40) + "1" + ")".repeat(40) + "\n"));
  }

  @ParameterizedTest
  @MethodSource("sources")
  void formatsLikeScalafmt(String path, String source) {
    for (int conf = 0; conf < CONFS.length; conf++) {
      assertMatchesScalafmt(path, conf, source);
    }
  }

  @Test
  void isNotAWasiCommand() {
    ExportSection exports =
        Parser.parse(new File(System.getProperty("plugin.wasm"))).exportSection();
    assertTrue(
        IntStream.range(0, exports.exportCount())
            .noneMatch(i -> "_start".equals(exports.getExport(i).name())));
  }

  @Test
  void speaksTheDprintSchemaVersionFour() {
    assertEquals(4, instance.export("dprint_plugin_version_4").apply()[0]);
  }

  @Test
  void reportsThePluginInformation() {
    long length = instance.export("get_plugin_info").apply()[0];
    assertTrue(read(length).contains("\"configKey\":\"scala\""));
  }

  @Test
  void matchesScalaFiles() {
    long length = instance.export("get_config_file_matching").apply(1)[0];
    assertEquals("{\"fileExtensions\":[\"scala\",\"sbt\",\"sc\"],\"fileNames\":[]}", read(length));
  }

  @Test
  void acceptsAValidConfiguration() {
    long length = instance.export("get_config_diagnostics").apply(2)[0];
    assertEquals("[]", read(length));
  }

  @ParameterizedTest
  @ValueSource(strings = {"version = 3.11.5\nnoSuchOption = true\n", "version = [\n"})
  void diagnosesAnInvalidConfiguration(String hocon) {
    send(pluginConfig(hocon));
    instance.export("register_config").apply(9);
    long length = instance.export("get_config_diagnostics").apply(9)[0];
    assertTrue(read(length).contains("\"propertyName\":\"scalafmtConf\""));
    instance.export("release_config").apply(9);
  }

  @Test
  void formatsWithTheOptionsOfTheConfiguration() {
    String source =
        "object A {\n  def f(a: Int, b: Int, c: Int, d: Int, e: Int, f: Int, g: Int) = 1\n}\n";
    assertEquals(1, format("A.scala", 1, source));
    assertEquals(released("A.scala", OPTIONS_CONF, source), formatted());
    assertTrue(released("A.scala", OPTIONS_CONF, source).contains("\n"));
  }

  @Test
  void reportsSyntaxErrorsAndFormatsTheNextFile() {
    assertEquals(2, format("A.scala", 0, "class Broken {\n  def f( {\n}\n"));
    assertFalse(errorText().isEmpty());
    assertEquals(1, format("A.scala", 0, "val   a = 1\n"));
    assertEquals("val a = 1\n", formatted());
  }

  @Test
  void leavesFormattedSourceUnchanged() {
    assertEquals(0, format("A.scala", 0, "val a = 1\n"));
  }

  @Test
  void keepsWorkingAfterManyFilesInOneInstance() {
    // The weak references that TeaVM compiles lose their referents, so the plugin keeps them
    // strong.
    for (int i = 0; i < 3_000; i++) {
      assertEquals(1, format("A.scala", 0, "object A { val  a=1 }\n"), "file " + i);
    }
  }
}
