package dev.omega24.geode.loader;

import static java.lang.constant.ConstantDescs.CD_Object;
import static java.lang.constant.ConstantDescs.CD_int;
import static java.lang.constant.ConstantDescs.CD_void;

import com.sun.tools.attach.VirtualMachine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.MethodModel;
import java.lang.classfile.MethodTransform;
import java.lang.classfile.TypeKind;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.invoke.MethodType;
import java.lang.reflect.AccessFlag;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Asks our code at the start of a method of the game, put there and taken away while it runs. Only
 * for building: it needs {@code -Dgeode.dev=true}, {@code -Dgeode.agent=<jar>} and two arguments
 * that let a game load an agent by itself; mod/build.gradle.kts has them.
 */
public final class LiveHooks {
    /**
     * Null lets the method go on. Anything else is its answer, or for one without an answer only
     * says to leave out the rest.
     */
    public interface Hook {
        Object ask(Object self, Object[] args);
    }

    private record InstalledHook(
            int id, Class<?> owner, String method, String type, Class<?> answer, Hook hook) {
        boolean isIn(MethodModel model) {
            return model.methodName().equalsString(method) && model.methodType().equalsString(type);
        }
    }

    private static final Logger LOG = LoggerFactory.getLogger("Geode");

    /**
     * All hooks. The code of a class is always made from the plain one and all that stand here for
     * it.
     */
    private static final List<InstalledHook> HOOKS = new CopyOnWriteArrayList<>();

    private static final ClassDesc ME = ClassDesc.of(LiveHooks.class.getName());
    private static Instrumentation tool;
    private static int last;
    private static Throwable failed;

    private LiveHooks() {}

    /**
     * The agent comes with the first hook, so a game without hooks runs as that of a player, and a
     * jar that is not there does not stop the start.
     */
    private static Instrumentation tool() {
        String jar = System.getProperty("geode.agent");
        if (tool != null || jar == null || !Boolean.getBoolean("geode.dev")) return tool;
        try {
            var self = VirtualMachine.attach(String.valueOf(ProcessHandle.current().pid()));
            self.loadAgent(jar);
            self.detach();
            var agent = Class.forName("geodeagent.Agent", true, ClassLoader.getSystemClassLoader());
            tool = (Instrumentation) agent.getField("tool").get(null);
            tool.addTransformer(new HookRewriter(), true);
        } catch (Exception | LinkageError e) {
            LOG.error("Geode loader: The agent did not load", e);
        }
        return tool;
    }

    public static boolean isThere() {
        return tool() != null;
    }

    /**
     * {@code type} is the descriptor, needed only when several methods have the name. Returns what
     * takes the hook away. A place that is not there is one line in the log, and nothing else.
     */
    public static Runnable hook(Class<?> owner, String method, String type, Hook hook) {
        String where = owner.getName() + "." + method + (type == null ? "" : type);
        if (tool() == null) {
            LOG.error("Geode loader: No hook at {}: this game runs without the agent", where);
            return () -> {};
        }
        List<Method> found =
                Arrays.stream(owner.getDeclaredMethods())
                        .filter(it -> it.getName().equals(method) && !it.isBridge())
                        .filter(it -> type == null || type.equals(typeOf(it)))
                        .filter(it ->
                                (it.getModifiers() & (Modifier.ABSTRACT | Modifier.NATIVE)) == 0)
                        .toList();
        if (found.size() != 1) {
            String why =
                    found.isEmpty()
                            ? "there is no such method"
                            : "which one? " + found.stream().map(LiveHooks::typeOf).toList();
            LOG.error("Geode loader: No hook at {}: {}", where, why);
            return () -> {};
        }
        Class<?> answer =
                MethodType.methodType(found.getFirst().getReturnType()).wrap().returnType();
        InstalledHook installed =
                new InstalledHook(++last, owner, method, typeOf(found.getFirst()), answer, hook);
        HOOKS.add(installed);
        if (!redo(owner)) {
            HOOKS.remove(installed);
            redo(owner);
            return () -> {};
        }
        LOG.info("Geode loader: Hook at {}, {} in this class", where, count(owner));
        return () -> {
            if (!HOOKS.remove(installed)) return;
            redo(owner);
            LOG.info("Geode loader: No more hook at {}, {} in this class", where, count(owner));
        };
    }

    private static String typeOf(Method method) {
        return MethodType.methodType(method.getReturnType(), method.getParameterTypes())
                .descriptorString();
    }

    public static long count(Class<?> owner) {
        return HOOKS.stream().filter(it -> it.owner == owner).count();
    }

    /** Code that is gone may have left some behind. */
    static void clear() {
        if (HOOKS.isEmpty()) return;
        LOG.error("Geode loader: {} hooks were left behind", HOOKS.size());
        List<Class<?>> owners =
                new ArrayList<>(
                        HOOKS.stream().<Class<?>>map(InstalledHook::owner).distinct().toList());
        HOOKS.clear();
        owners.forEach(LiveHooks::redo);
    }

    private static boolean redo(Class<?> owner) {
        failed = null;
        try {
            tool.retransformClasses(owner);
        } catch (Exception | LinkageError e) {
            failed = e;
        }
        if (failed != null)
            LOG.error("Geode loader: {} did not take its hooks", owner.getName(), failed);
        return failed == null;
    }

    /** The changed methods call this. An answer that does not fit would end the game. */
    @SuppressWarnings("ModifyCollectionInEnhancedForLoop") // HOOKS is a CopyOnWriteArrayList.
    public static Object ask(int id, Object self, Object[] args) {
        for (InstalledHook installed : HOOKS) {
            if (installed.id != id) continue;
            Object answer = installed.hook.ask(self, args);
            if (answer == null
                    || installed.answer == Void.class
                    || installed.answer.isInstance(answer)) return answer;
            HOOKS.remove(installed);
            LOG.error(
                    "Geode loader: The hook at {}.{} is taken out: it answers {} and not {}",
                    installed.owner.getName(),
                    installed.method,
                    answer.getClass().getName(),
                    installed.answer.getName());
            redo(installed.owner);
        }
        return null;
    }

    private static final class HookRewriter implements ClassFileTransformer {
        @Override
        public byte[] transform(
                ClassLoader loader,
                String name,
                Class<?> type,
                ProtectionDomain domain,
                byte[] code) {
            List<InstalledHook> hooks = HOOKS.stream().filter(it -> it.owner == type).toList();
            if (type == null || hooks.isEmpty()) return null;
            try {
                return rewrite(code, hooks, loader);
            } catch (Exception | LinkageError e) {
                failed = e;
                return null;
            }
        }
    }

    private static byte[] rewrite(byte[] code, List<InstalledHook> hooks, ClassLoader loader) {
        var classes =
                ClassHierarchyResolver.ofResourceParsing(loader)
                        .orElse(ClassHierarchyResolver.ofClassLoading(loader));
        ClassFile file = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(classes));
        ClassTransform change =
                (builder, element) -> {
                    List<InstalledHook> here =
                            element instanceof MethodModel method
                                    ? hooks.stream().filter(it -> it.isIn(method)).toList()
                                    : List.of();
                    if (here.isEmpty()) builder.with(element);
                    else
                        builder.transformMethod(
                                (MethodModel) element, questions((MethodModel) element, here));
                };
        return file.transformClass(file.parse(code), change);
    }

    private static MethodTransform questions(MethodModel method, List<InstalledHook> here) {
        return MethodTransform.transformingCode(
                new CodeTransform() {
                    @Override
                    public void atStart(CodeBuilder out) {
                        boolean isStatic = method.flags().has(AccessFlag.STATIC);
                        here.forEach(
                                it -> question(out, it.id, method.methodTypeSymbol(), isStatic));
                    }

                    @Override
                    public void accept(CodeBuilder out, CodeElement part) {
                        out.with(part);
                    }
                });
    }

    private static void question(CodeBuilder out, int id, MethodTypeDesc type, boolean isStatic) {
        out.loadConstant(id);
        if (isStatic) out.aconst_null();
        else out.aload(0);
        out.loadConstant(type.parameterCount()).anewarray(CD_Object);
        for (int i = 0; i < type.parameterCount(); i++) {
            ClassDesc one = type.parameterType(i);
            out.dup().loadConstant(i).loadLocal(TypeKind.from(one), out.parameterSlot(i));
            if (one.isPrimitive())
                out.invokestatic(box(one), "valueOf", MethodTypeDesc.of(box(one), one));
            out.aastore();
        }
        out.invokestatic(
                ME, "ask", MethodTypeDesc.of(CD_Object, CD_int, CD_Object, CD_Object.arrayType()));
        var goOn = out.newLabel();
        out.dup().ifnull(goOn);
        ClassDesc back = type.returnType();
        if (back.equals(CD_void)) {
            out.pop().return_();
        } else if (back.isPrimitive()) {
            out.checkcast(box(back))
                    .invokevirtual(box(back), back.displayName() + "Value", MethodTypeDesc.of(back))
                    .return_(TypeKind.from(back));
        } else {
            out.checkcast(back).areturn();
        }
        out.labelBinding(goOn).pop();
    }

    private static ClassDesc box(ClassDesc type) {
        return MethodType.fromMethodDescriptorString("()" + type.descriptorString(), null)
                .wrap()
                .returnType()
                .describeConstable()
                .orElseThrow();
    }
}
