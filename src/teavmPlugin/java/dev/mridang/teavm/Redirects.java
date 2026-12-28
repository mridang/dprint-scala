package dev.mridang.teavm;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.teavm.model.BasicBlock;
import org.teavm.model.ClassHolder;
import org.teavm.model.ClassHolderTransformer;
import org.teavm.model.ClassHolderTransformerContext;
import org.teavm.model.ElementModifier;
import org.teavm.model.FieldReference;
import org.teavm.model.Instruction;
import org.teavm.model.MethodDescriptor;
import org.teavm.model.MethodHolder;
import org.teavm.model.MethodReference;
import org.teavm.model.Program;
import org.teavm.model.ValueType;
import org.teavm.model.Variable;
import org.teavm.model.instructions.ConstructInstruction;
import org.teavm.model.instructions.ExitInstruction;
import org.teavm.model.instructions.GetFieldInstruction;
import org.teavm.model.instructions.InvocationType;
import org.teavm.model.instructions.InvokeInstruction;
import org.teavm.model.instructions.MonitorEnterInstruction;
import org.teavm.model.instructions.MonitorExitInstruction;
import org.teavm.model.instructions.StringConstantInstruction;
import org.teavm.vm.spi.TeaVMHost;
import org.teavm.vm.spi.TeaVMPlugin;

/**
 * A TeaVM compiler plugin that adapts the classes TeaVM compiles for scalafmt. It redirects the JDK
 * calls that TeaVM's class library lacks to the plugin's {@code Shim}, removes the threading that
 * WebAssembly cannot run, replaces {@code WeakReference} with {@code StrongReference}, and rewrites
 * the regular expressions that TeaVM's engine does not support.
 */
public final class Redirects implements TeaVMPlugin, ClassHolderTransformer {
  private static final String SHIM = "dev.mridang.dprint.Shim";
  private static final String WEAK = "java.lang.ref.WeakReference";
  private static final String STRONG = "dev.mridang.dprint.StrongReference";

  /** The regular expression engine of TeaVM has no {@code \\R}. */
  private static final String ANY_LINE_BREAK = "(?:\\r\\n|[\\n\\x0B\\f\\r\\x85\\u2028\\u2029])";

  /** Calls that wait for another thread. There is none, so they are dropped. */
  private static final Set<String> WAITS =
      Set.of("java.lang.Thread.sleep", "java.lang.Thread.join", "java.lang.Object.wait");

  private static final Map<String, String> CALLS = new HashMap<>();

  static {
    redirectCall(
        "java.lang.Class",
        "getName()Ljava/lang/String;",
        "className(Ljava/lang/Class;)Ljava/lang/String;");
    redirectStatic("java.util.Arrays", "copyOfRange([Ljava/lang/Object;II)[Ljava/lang/Object;");
    redirectStatic("java.util.Arrays", "copyOfRange([CII)[C");
    redirectStatic("java.util.Arrays", "copyOfRange([III)[I");
    redirectStatic("java.util.Arrays", "copyOfRange([BII)[B");
    redirectStatic("java.util.Arrays", "copyOfRange([JII)[J");
    redirectCall(
        "java.util.Properties",
        "load(Ljava/io/Reader;)V",
        "loadProperties(Ljava/util/Properties;Ljava/io/Reader;)V");
    redirectCall("java.lang.System", "getenv()Ljava/util/Map;", "getenv()Ljava/util/Map;");
    redirectCall(
        "java.lang.ClassLoader",
        "getResources(Ljava/lang/String;)Ljava/util/Enumeration;",
        "getResources(Ljava/lang/ClassLoader;Ljava/lang/String;)Ljava/util/Enumeration;");
    redirectCall(
        "java.io.File",
        "toPath()Ljava/nio/file/Path;",
        "toPath(Ljava/io/File;)Ljava/nio/file/Path;");
  }

  private static void redirectStatic(String owner, String method) {
    redirectCall(owner, method, method);
  }

  private static void redirectCall(String owner, String method, String shimMethod) {
    CALLS.put(owner + "." + method, shimMethod);
  }

  @Override
  public void install(TeaVMHost host) {
    host.add(this);
  }

  @Override
  public void transformClass(ClassHolder cls, ClassHolderTransformerContext context) {
    String owner = cls.getName();
    if (WEAK.equals(cls.getParent())) {
      cls.setParent(STRONG);
    }
    for (MethodHolder method : cls.getMethods()) {
      useStrongReferences(method);
      removeThreading(method);
      if (owner.equals("java.net.impl.XHRURLConnection")
          && method.getName().equals("performRequest")) {
        dropRequest(method);
      }
      if ((owner.equals("java.net.impl.XHRURLConnection") && method.getName().equals("connect"))
          || (owner.equals("java.lang.Class") && method.getName().equals("initializeImpl"))) {
        empty(method);
      }
      if (owner.equals("java.lang.Math")
          && (method.getName().equals("ceil") || method.getName().equals("sqrt"))) {
        // TeaVM imports these from the host, and dprint supplies no imports.
        implementInShim(method);
      }
    }
    if (owner.equals(SHIM) || owner.startsWith("org.teavm.")) {
      return;
    }
    for (MethodHolder method : cls.getMethods()) {
      Program program = method.getProgram();
      if (owner.equals("scala.reflect.ClassTag$")
          && method.getName().equals("apply")
          && method.parameterCount() == 1) {
        computeTag(method);
      } else if (program != null) {
        redirect(program);
      }
    }
  }

  /**
   * Removes locks and waits, which TeaVM would turn into coroutines that it cannot compile here,
   * and rewrites the line break pattern.
   */
  private static void removeThreading(MethodHolder method) {
    method.getModifiers().remove(ElementModifier.SYNCHRONIZED);
    Program program = method.getProgram();
    if (program == null) {
      return;
    }
    for (BasicBlock block : program.getBasicBlocks()) {
      Instruction next = block.getFirstInstruction();
      while (next != null) {
        Instruction instruction = next;
        next = instruction.getNext();
        if (instruction instanceof MonitorEnterInstruction
            || instruction instanceof MonitorExitInstruction
            || (instruction instanceof InvokeInstruction invoke
                && WAITS.contains(
                    invoke.getMethod().getClassName() + "." + invoke.getMethod().getName()))) {
          instruction.delete();
        } else if (instruction instanceof StringConstantInstruction constant
            && constant.getConstant().contains("\\h")) {
          constant.setConstant(horizontalSpace(constant.getConstant()));
        } else if (instruction instanceof StringConstantInstruction constant
            && constant.getConstant().contains("\\R")) {
          constant.setConstant(constant.getConstant().replace("\\R", ANY_LINE_BREAK));
        }
      }
    }
  }

  /** Creates and calls {@code StrongReference} where the code names {@code WeakReference}. */
  private static void useStrongReferences(MethodHolder method) {
    Program program = method.getProgram();
    if (program == null) {
      return;
    }
    for (BasicBlock block : program.getBasicBlocks()) {
      for (Instruction instruction : block) {
        if (instruction instanceof ConstructInstruction construct
            && WEAK.equals(construct.getType())) {
          construct.setType(STRONG);
        } else if (instruction instanceof org.teavm.model.instructions.CastInstruction cast
            && cast.getTargetType().equals(ValueType.object(WEAK))) {
          cast.setTargetType(ValueType.object(STRONG));
        } else if (instruction instanceof InvokeInstruction invoke
            && WEAK.equals(invoke.getMethod().getClassName())) {
          invoke.setMethod(new MethodReference(STRONG, invoke.getMethod().getDescriptor()));
        }
      }
    }
  }

  private static void redirect(Program program) {
    for (BasicBlock block : program.getBasicBlocks()) {
      for (Instruction instruction : block) {
        if (instruction instanceof InvokeInstruction invoke) {
          redirect(invoke);
        }
      }
    }
  }

  private static void redirect(InvokeInstruction invoke) {
    MethodReference target = invoke.getMethod();
    String shimMethod = CALLS.get(target.getClassName() + "." + target.getDescriptor());
    if (shimMethod == null) {
      return;
    }
    List<Variable> arguments = new ArrayList<>();
    Variable instance = invoke.getInstance();
    if (instance != null) {
      arguments.add(instance);
    }
    arguments.addAll(invoke.getArguments());
    invoke.setInstance(null);
    invoke.setType(InvocationType.SPECIAL);
    invoke.setArguments(arguments.toArray(new Variable[0]));
    invoke.setMethod(new MethodReference(SHIM, MethodDescriptor.parse(shimMethod)));
  }

  /** Gives a method that TeaVM imports from the host a body that calls the shim. */
  private static void implementInShim(MethodHolder method) {
    method.getAnnotations().remove("org.teavm.interop.Import");
    method.getModifiers().remove(ElementModifier.NATIVE);
    Program program = new Program();
    program.createVariable();
    Variable argument = program.createVariable();
    Variable value = program.createVariable();
    InvokeInstruction invoke = new InvokeInstruction();
    invoke.setType(InvocationType.SPECIAL);
    invoke.setMethod(new MethodReference(SHIM, MethodDescriptor.parse(method.getName() + "(D)D")));
    invoke.setArguments(argument);
    invoke.setReceiver(value);
    ExitInstruction exit = new ExitInstruction();
    exit.setValueToReturn(value);
    BasicBlock block = program.createBasicBlock();
    block.add(invoke);
    block.add(exit);
    method.setProgram(program);
  }

  /** The browser HTTP client is asynchronous, which makes all its callers coroutines. */
  private static void dropRequest(MethodHolder method) {
    method.getAnnotations().remove("org.teavm.interop.Async");
    method.getModifiers().remove(ElementModifier.NATIVE);
    Program program = new Program();
    program.createVariable();
    Variable value = program.createVariable();
    org.teavm.model.instructions.NullConstantInstruction none =
        new org.teavm.model.instructions.NullConstantInstruction();
    none.setReceiver(value);
    ExitInstruction exit = new ExitInstruction();
    exit.setValueToReturn(value);
    BasicBlock block = program.createBasicBlock();
    block.add(none);
    block.add(exit);
    method.setProgram(program);
  }

  private static void empty(MethodHolder method) {
    method.getModifiers().remove(ElementModifier.NATIVE);
    Program program = new Program();
    for (int i = 0; i <= method.parameterCount(); i++) {
      program.createVariable();
    }
    program.createBasicBlock().add(new ExitInstruction());
    method.setProgram(program);
  }

  /** {@code ClassTag.apply} computes the tag every time, without its ClassValue cache. */
  private static void computeTag(MethodHolder method) {
    Program program = new Program();
    program.createVariable();
    Variable type = program.createVariable();
    Variable cache = program.createVariable();
    Variable value = program.createVariable();
    String owner = "scala.reflect.ClassTag$cache$";
    GetFieldInstruction get = new GetFieldInstruction();
    get.setField(new FieldReference(owner, "MODULE$"));
    get.setFieldType(ValueType.object(owner));
    get.setReceiver(cache);
    InvokeInstruction invoke = new InvokeInstruction();
    invoke.setType(InvocationType.VIRTUAL);
    invoke.setInstance(cache);
    invoke.setMethod(
        new MethodReference(
            owner,
            MethodDescriptor.parse("computeTag(Ljava/lang/Class;)Lscala/reflect/ClassTag;")));
    invoke.setArguments(type);
    invoke.setReceiver(value);
    ExitInstruction exit = new ExitInstruction();
    exit.setValueToReturn(value);
    BasicBlock block = program.createBasicBlock();
    block.add(get);
    block.add(invoke);
    block.add(exit);
    method.setProgram(program);
  }

  /** The regular expression engine of TeaVM has no {@code \\h}. */
  private static String horizontalSpace(String pattern) {
    String set = " \\t\\xA0\\u1680\\u180e\\u2000-\\u200a\\u202f\\u205f\\u3000";
    StringBuilder out = new StringBuilder();
    int depth = 0;
    for (int i = 0; i < pattern.length(); i++) {
      char c = pattern.charAt(i);
      if (c == '\\' && i + 1 < pattern.length()) {
        char next = pattern.charAt(++i);
        if (next == 'h') {
          out.append(depth > 0 ? set : "[" + set + "]");
        } else {
          out.append(c).append(next);
        }
        continue;
      }
      if (c == '[') {
        depth++;
      } else if (c == ']') {
        depth--;
      }
      out.append(c);
    }
    return out.toString();
  }
}
