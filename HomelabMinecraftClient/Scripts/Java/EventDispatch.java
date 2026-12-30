import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

// Build-time changes to the application's private copy of NeoForge Bus 8.0.5.
// Keep the dispatch loop, listener snapshots and exception handling intact.
public final class EventDispatch implements Opcodes {
    private static final String BUS = "net/neoforged/bus/";
    private static final String INDEX = BUS + "BoundListeners$Index";
    private static final String LIST = "L" + BUS + "ListenerList;";
    private static final String SLOTS = "homelab$listenerIndex";
    private static final String POLICY = "homelab$receiveCanceled";

    private static byte[] patch(Path file, String sha, boolean subscriber) throws Exception {
        byte[] original = Files.readAllBytes(file);
        if (!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original)).equals(sha))
            throw new IllegalStateException("Unexpected NeoForge Bus bytecode: " + file);
        ClassReader reader = new ClassReader(original);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_FRAMES);
        String owner = reader.getClassName();
        if (subscriber)
            writer.visitField(ACC_PRIVATE | ACC_FINAL | ACC_SYNTHETIC, POLICY, "Z", null, null).visitEnd();
        else
            writer.visitField(ACC_PRIVATE | ACC_FINAL | ACC_SYNTHETIC, SLOTS, "L" + INDEX + ";", null, null).visitEnd();
        reader.accept(new ClassVisitor(ASM9, writer) {
            @Override public MethodVisitor visitMethod(int access, String name, String desc,
                                                        String signature, String[] errors) {
                MethodVisitor method = super.visitMethod(access, name, desc, signature, errors);
                if (subscriber) {
                    if (name.equals("<init>") || name.equals("invoke")) return cachePolicy(method, owner, name);
                } else if (name.equals("post") && (access & ACC_PUBLIC) != 0) {
                    return dispatch(method, owner);
                } else if (name.equals("<init>") && desc.startsWith("(L" + BUS + "api/IEventExceptionHandler;")) {
                    return new MethodVisitor(ASM9, method) {
                        @Override public void visitInsn(int op) {
                            if (op == RETURN) {
                                mv.visitVarInsn(ALOAD, 0);
                                mv.visitTypeInsn(NEW, INDEX);
                                mv.visitInsn(DUP);
                                mv.visitMethodInsn(INVOKESPECIAL, INDEX, "<init>", "()V", false);
                                mv.visitFieldInsn(PUTFIELD, owner, SLOTS, "L" + INDEX + ";");
                            }
                            super.visitInsn(op);
                        }
                    };
                } else if (name.equals("getListenerList") && desc.equals("(Ljava/lang/Class;)" + LIST)) {
                    return indexLists(method, owner);
                }
                return method;
            }
        }, 0);
        return writer.toByteArray();
    }

    // Registration and unregister still use the original LockHelper map.
    // On a cold lookup, let Bus validate the superclass chain and install
    // the canonical list first, including concurrent construction races.
    private static MethodVisitor indexLists(MethodVisitor method, String owner) {
        return new MethodVisitor(ASM9, method) {
            private void index() {
                mv.visitVarInsn(ALOAD, 0);
                mv.visitFieldInsn(GETFIELD, owner, SLOTS, "L" + INDEX + ";");
            }

            @Override public void visitCode() {
                super.visitCode();
                Label miss = new Label();
                index();
                mv.visitVarInsn(ALOAD, 1);
                mv.visitMethodInsn(INVOKEVIRTUAL, INDEX, "find", "(Ljava/lang/Class;)" + LIST, false);
                mv.visitInsn(DUP);
                mv.visitJumpInsn(IFNULL, miss);
                mv.visitInsn(ARETURN);
                mv.visitLabel(miss);
                mv.visitInsn(POP);
            }

            @Override public void visitInsn(int op) {
                if (op == ARETURN) {
                    index();
                    mv.visitInsn(SWAP);
                    mv.visitVarInsn(ALOAD, 1);
                    mv.visitMethodInsn(INVOKEVIRTUAL, INDEX, "remember", "(" + LIST + "Ljava/lang/Class;)" + LIST, false);
                }
                super.visitInsn(op);
            }
        };
    }

    private static MethodVisitor cachePolicy(MethodVisitor method, String owner, String name) {
        return new MethodVisitor(ASM9, method) {
            @Override public void visitFieldInsn(int op, String target, String field, String desc) {
                if (!field.equals("subInfo")) {
                    super.visitFieldInsn(op, target, field, desc);
                    return;
                }
                if (op == PUTFIELD) {
                    super.visitFieldInsn(op, target, field, desc);
                    // Only the annotation value is constant. Never cache the
                    // event's cancellation state across handlers or posts.
                    Label absent = new Label();
                    mv.visitVarInsn(ALOAD, 0);
                    mv.visitFieldInsn(GETFIELD, target, field, desc);
                    mv.visitJumpInsn(IFNULL, absent);
                    mv.visitVarInsn(ALOAD, 0);
                    mv.visitVarInsn(ALOAD, 0);
                    mv.visitFieldInsn(GETFIELD, target, field, desc);
                    mv.visitMethodInsn(INVOKEINTERFACE, BUS + "api/SubscribeEvent", "receiveCanceled", "()Z", true);
                    mv.visitFieldInsn(PUTFIELD, owner, POLICY, "Z");
                    mv.visitLabel(absent);
                } else {
                    // Preserve the original failure for manually constructed
                    // listeners without a SubscribeEvent annotation.
                    mv.visitInsn(DUP);
                    mv.visitFieldInsn(GETFIELD, target, field, desc);
                    Label present = new Label();
                    mv.visitJumpInsn(IFNONNULL, present);
                    mv.visitInsn(POP);
                    mv.visitInsn(ACONST_NULL);
                    mv.visitInsn(ATHROW);
                    mv.visitLabel(present);
                    mv.visitFieldInsn(GETFIELD, owner, POLICY, "Z");
                }
            }

            @Override public void visitMethodInsn(int op, String target, String called, String desc, boolean itf) {
                if (name.equals("invoke") && called.equals("receiveCanceled")) return;
                super.visitMethodInsn(op, target, called, desc, itf);
            }
        };
    }

    private static MethodVisitor dispatch(MethodVisitor method, String owner) {
        return new MethodVisitor(ASM9, method) {
            @Override public void visitMethodInsn(int op, String target, String called, String desc, boolean itf) {
                if (target.equals(owner) && called.equals("doPostChecks")) {
                    // This final flag also accounts for the JVM override.
                    Label skip = new Label(), checked = new Label();
                    mv.visitVarInsn(ALOAD, 0);
                    mv.visitFieldInsn(GETFIELD, owner, "checkTypesOnDispatch", "Z");
                    mv.visitJumpInsn(IFEQ, skip);
                    super.visitMethodInsn(op, target, called, desc, itf);
                    mv.visitJumpInsn(GOTO, checked);
                    mv.visitLabel(skip);
                    mv.visitInsn(POP2);
                    mv.visitLabel(checked);
                    return;
                }
                if (target.equals(owner) && called.equals("post")) {
                    // Stack: bus, event, current listener snapshot. Always
                    // ask ListenerList first, even after a previous empty post.
                    Label nonempty = new Label();
                    mv.visitInsn(DUP);
                    mv.visitInsn(ARRAYLENGTH);
                    mv.visitJumpInsn(IFNE, nonempty);
                    mv.visitInsn(POP);
                    mv.visitInsn(SWAP);
                    mv.visitInsn(POP);
                    mv.visitInsn(ARETURN);
                    mv.visitLabel(nonempty);
                }
                super.visitMethodInsn(op, target, called, desc, itf);
            }
        };
    }

    // Cache the target rather than a constructor for a per-method hidden
    // class. Keep the original lookup, access checks, asType and error path.
    private static void bindListeners(Path factory) throws Exception {
        byte[] original = Files.readAllBytes(factory);
        if (!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original))
                .equals("807424c87435f908d9a75b9fe52b43ab2e2925e97affb7b4e4057c8808485ed0"))
            throw new IllegalStateException("Unsupported listener factory");
        var reader = new ClassReader(original);
        var type = new ClassNode();
        reader.accept(type, 0);
        int sites = 0;
        for (var method : type.methods) {
            if (method.name.equals("createWrapper0")) {
                for (var insn : method.instructions) {
                    if (!(insn instanceof MethodInsnNode call) || !call.name.equals("asType")) continue;
                    // Retain labels for the existing ReflectiveOperationException handler.
                    var next = insn.getNext();
                    while (next.getOpcode() != ARETURN) {
                        var current = next;
                        next = current.getNext();
                        if (!(current instanceof LabelNode)) method.instructions.remove(current);
                    }
                    method.localVariables.clear();
                    sites++;
                    break;
                }
            } else if (method.name.equals("create")) {
                for (var insn : method.instructions) {
                    if (!(insn instanceof MethodInsnNode call) || !call.owner.equals("java/lang/invoke/MethodHandle")
                            || !call.name.equals("invoke")) continue;
                    call.setOpcode(INVOKESTATIC);
                    call.owner = BUS + "BoundListeners";
                    call.name = "create";
                    call.desc = "(Ljava/lang/invoke/MethodHandle;" + call.desc.substring(1);
                    sites++;
                }
            }
        }
        if (sites != 3) throw new IllegalStateException("Unexpected listener binding");
        var writer = new ClassWriter(reader, ClassWriter.COMPUTE_FRAMES);
        type.accept(writer);
        Files.write(factory, writer.toByteArray());
    }

    public static void main(String[] args) throws Exception {
        try (var jar = FileSystems.newFileSystem(Path.of(args[0]), Map.of())) {
            Path listener = jar.getPath("/" + BUS + "SubscribeEventListener.class");
            Path bus = jar.getPath("/" + BUS + "EventBus.class");
            byte[] cached = patch(listener, "2dc270df84436f3458564e2a9542cf4a175d9b2426db70917672397998e0efd0", true);
            byte[] dispatch = patch(bus, "cda8876c904d1374f77bbff02e8cdb01fba48ae0f528c69713eaefa11b5128a4", false);
            bindListeners(jar.getPath("/" + BUS + "EventListenerFactory.class"));
            for (String suffix : new String[]{"", "$Static", "$Instance", "$Index", "$Entry"}) {
                String name = BUS + "BoundListeners" + suffix + ".class";
                Files.copy(Path.of(args[1], name), jar.getPath("/" + name));
            }
            Files.write(listener, cached);
            Files.write(bus, dispatch);
        }
    }
}
