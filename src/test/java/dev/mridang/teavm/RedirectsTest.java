package dev.mridang.teavm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.teavm.model.BasicBlock;
import org.teavm.model.ClassHolder;
import org.teavm.model.MethodDescriptor;
import org.teavm.model.MethodHolder;
import org.teavm.model.MethodReference;
import org.teavm.model.Program;
import org.teavm.model.ValueType;
import org.teavm.model.instructions.ExitInstruction;
import org.teavm.model.instructions.InvocationType;
import org.teavm.model.instructions.InvokeInstruction;

class RedirectsTest {
  private static final MethodReference PROCESSORS =
      new MethodReference("java.lang.Runtime", MethodDescriptor.parse("availableProcessors()I"));

  private static final MethodReference CLASS_NAME =
      new MethodReference("java.lang.Class", MethodDescriptor.parse("getName()Ljava/lang/String;"));

  // The transformer does not read its context, so the tests pass none.
  @SuppressWarnings("NullAway")
  private static void transform(ClassHolder type) {
    new Redirects().transformClass(type, null);
  }

  private static InvokeInstruction callFrom(String className, MethodReference target) {
    Program program = new Program();
    InvokeInstruction call = new InvokeInstruction();
    call.setType(InvocationType.VIRTUAL);
    call.setInstance(program.createVariable());
    call.setMethod(target);
    BasicBlock block = program.createBasicBlock();
    block.add(call);
    MethodHolder method = new MethodHolder("run", ValueType.VOID);
    method.setProgram(program);
    ClassHolder type = new ClassHolder(className);
    type.addMethod(method);
    transform(type);
    return call;
  }

  @Test
  void redirectsClassNamesToTheShim() {
    InvokeInstruction call = callFrom("example.Caller", CLASS_NAME);
    assertEquals("dev.mridang.dprint.Shim", call.getMethod().getClassName());
    assertNull(call.getInstance());
    assertEquals(1, call.getArguments().size());
  }

  @Test
  void leavesTheClassLibraryUnchanged() {
    assertEquals(PROCESSORS, callFrom("java.util.Caller", PROCESSORS).getMethod());
  }

  @Test
  void dropsCallsThatWaitForAnotherThread() {
    InvokeInstruction call =
        callFrom(
            "example.Caller",
            new MethodReference("java.lang.Thread", MethodDescriptor.parse("sleep(J)V")));
    assertNull(call.getProgram());
  }

  @Test
  void replacesWeakReferencesWithStrongOnes() {
    ClassHolder type = new ClassHolder("example.Cache");
    type.setParent("java.lang.ref.WeakReference");
    transform(type);
    assertEquals("dev.mridang.dprint.StrongReference", type.getParent());
  }

  @Test
  void emptiesClassInitialisationThatWebAssemblyCannotRun() {
    Program program = new Program();
    InvokeInstruction call = new InvokeInstruction();
    call.setType(InvocationType.SPECIAL);
    call.setMethod(new MethodReference("example.Target", MethodDescriptor.parse("run()V")));
    program.createBasicBlock().add(call);
    MethodHolder method = new MethodHolder("initializeImpl", ValueType.VOID);
    method.setProgram(program);
    ClassHolder type = new ClassHolder("java.lang.Class");
    type.addMethod(method);
    transform(type);
    assertEquals(
        ExitInstruction.class,
        method.getProgram().basicBlockAt(0).getFirstInstruction().getClass());
  }
}
