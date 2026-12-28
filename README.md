# dprint-scala

dprint-scala is a [dprint](https://dprint.dev) plugin that formats Scala code with [scalafmt](https://scalameta.org/scalafmt/) 3.11.5.

The plugin is a WebAssembly file built from the released scalafmt. It formats the same as the `scalafmt` command line for the same configuration, one pass for one file. The machine that runs it needs no Java runtime.

## Usage

Add the plugin to your dprint configuration.

```json
{
  "$schema": "https://dprint.dev/schemas/v0.json",
  "plugins": [
    "https://github.com/mridang/dprint-scala/releases/download/v1.0.0/scala.wasm"
  ],
  "includes": ["**/*.{scala,sbt,sc}"]
}
```

```bash
dprint fmt
```

## Configuration

A dprint plugin cannot read files, so the contents of `.scalafmt.conf` go in the `scalafmtConf` setting of the `scala` section as a string. Without it, the plugin uses `version = 3.11.5` and `runner.dialect = scala213`.

```json
{
  "scala": {
    "scalafmtConf": "version = 3.11.5\nmaxColumn = 100\nrunner.dialect = scala3"
  }
}
```

A configuration that scalafmt rejects is reported by dprint as a diagnostic, and no file is formatted with it.

Options that name files are not supported: `project.includePaths`, `project.excludePaths`, `project.git` and `fileOverride` are not applied, because the plugin cannot read files, and dprint chooses which files to format. Options that read the environment or `.properties` files, and the `${?ENV}` substitutions, are not supported either. Range formatting is not supported. The dialect of a file is taken from its name: `.sbt` and `.sc` files are formatted as scripts.

## Building

The build needs JDK 21, which `devbox shell` installs. Gradle downloads the pinned Binaryen itself. `./gradlew wasm` writes `build/scala.wasm`.

```bash
./gradlew wasm
./gradlew check
```

scalafmt 3.11.5 comes from Maven Central. scalafmt reads Scala with the scalameta parsers and reads its configuration with HOCON, which need threads, files and reflection that WebAssembly does not have. The few classes that cannot run are replaced by stand-ins in `src/main/java`. The Wasm is built with TeaVM 0.12.3, the last release with a plain linear-memory WebAssembly backend. `src/teavmPlugin` is a TeaVM compiler plugin that redirects the JDK calls that TeaVM lacks and rewrites the code that WebAssembly cannot run. The tests format scalafmt's own test cases with both the Wasm and the released scalafmt, and compare the results.

Error messages do not carry Java stack traces, which keeps the file small.

## License

Apache License 2.0.
