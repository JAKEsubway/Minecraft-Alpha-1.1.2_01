import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.tree.*;

/**
 * Rewrites a desktop Minecraft jar so its references to LWJGL / AWT / ImageIO /
 * javax.sound / applets point at the mcshim package instead.
 *   java Remap in.jar out-classes.jar out-resources.zip
 */
public class Remap {
    static final String[][] MAP = {
        {"org/lwjgl/", "mcshim/lwjgl/"},
        {"java/awt/", "mcshim/awt/"},
        {"java/applet/", "mcshim/applet/"},
        {"javax/imageio/", "mcshim/imageio/"},
        {"javax/sound/", "mcshim/sound/"},
        {"javax/swing/", "mcshim/swing/"},
    };

    public static String map(String n) {
        for (String[] m : MAP) if (n.startsWith(m[0])) return m[1] + n.substring(m[0].length());
        return n;
    }

    /** Redirect Collections.sort(List, Comparator) / Arrays.sort(Object[], Comparator) to mcshim.SafeSort. */
    static final class SafeSorts extends ClassVisitor {
        SafeSorts(ClassVisitor cv) { super(Opcodes.ASM9, cv); }
        public MethodVisitor visitMethod(int acc, String n, String d, String sig, String[] ex) {
            return new MethodVisitor(Opcodes.ASM9, super.visitMethod(acc, n, d, sig, ex)) {
                public void visitMethodInsn(int op, String owner, String name, String desc, boolean itf) {
                    if (op == Opcodes.INVOKEVIRTUAL && owner.equals("java/net/URL") && name.equals("openConnection") && desc.equals("()Ljava/net/URLConnection;")) {
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, "mcshim/Net", "openConnection", "(Ljava/net/URL;)Ljava/net/URLConnection;", false);
                        return;
                    }
                    if (op == Opcodes.INVOKEVIRTUAL && owner.equals("java/net/URL") && name.equals("openStream")) {
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, "mcshim/Net", "openStream", "(Ljava/net/URL;)Ljava/io/InputStream;", false);
                        return;
                    }
                    if (op == Opcodes.INVOKESTATIC && name.equals("sort")
                            && ((owner.equals("java/util/Collections") && desc.equals("(Ljava/util/List;Ljava/util/Comparator;)V"))
                            || (owner.equals("java/util/Arrays") && desc.equals("([Ljava/lang/Object;Ljava/util/Comparator;)V")))) {
                        super.visitMethodInsn(op, "mcshim/SafeSort", "sort", desc, false);
                        return;
                    }
                    super.visitMethodInsn(op, owner, name, desc, itf);
                }
            };
        }
    }

    /** At the end of every Minecraft constructor: mcshim.Hooks.minecraft = this; */
    static final class HookMinecraft extends ClassVisitor {
        HookMinecraft(ClassVisitor cv) { super(Opcodes.ASM9, cv); }
        public MethodVisitor visitMethod(int acc, String n, String d, String sig, String[] ex) {
            MethodVisitor mv = super.visitMethod(acc, n, d, sig, ex);
            if (!n.equals("<init>")) return mv;
            return new MethodVisitor(Opcodes.ASM9, mv) {
                public void visitInsn(int op) {
                    if (op == Opcodes.RETURN) {
                        super.visitVarInsn(Opcodes.ALOAD, 0);
                        super.visitFieldInsn(Opcodes.PUTSTATIC, "mcshim/Hooks", "minecraft", "Ljava/lang/Object;");
                    }
                    super.visitInsn(op);
                }
                public void visitMaxs(int stack, int locals) { super.visitMaxs(Math.max(stack, 1), locals); }
            };
        }
    }

    /**
     * Indev 20100223 only (its main class is net/minecraft/client/d): calls into
     * mcshim.IndevLevels so the five "online" level slots save and load local
     * files (in this version they did nothing), and the pause menu gets a
     * "Quit to title" button. Each entry: class, method+descriptor, where
     * ("start" or "end"), shim method, and its descriptor (args: this[, first arg]).
     */
    static final String[][] INDEV_PATCHES = {
        {"net/minecraft/client/c/e", "a(I)V", "start", "loadSlot", "(Ljava/lang/Object;I)V"},
        {"net/minecraft/client/c/p", "a(Lnet/minecraft/client/c/r;)V", "start", "nameScreenButton", "(Ljava/lang/Object;Ljava/lang/Object;)V"},
        {"net/minecraft/client/c/b", "b()V", "end", "pauseMenuButtons", "(Ljava/lang/Object;)V"},
        {"net/minecraft/client/c/b", "a(Lnet/minecraft/client/c/r;)V", "start", "pauseMenuAction", "(Ljava/lang/Object;Ljava/lang/Object;)V"},
    };

    static final class IndevPatches extends ClassVisitor {
        private String cls;
        IndevPatches(ClassVisitor cv) { super(Opcodes.ASM9, cv); }
        public void visit(int v, int acc, String name, String sig, String sup, String[] itf) {
            cls = name;
            super.visit(v, acc, name, sig, sup, itf);
        }
        public MethodVisitor visitMethod(int acc, String n, String d, String sig, String[] ex) {
            MethodVisitor mv = super.visitMethod(acc, n, d, sig, ex);
            for (final String[] p : INDEV_PATCHES) {
                if (!p[0].equals(cls) || !p[1].equals(n + d)) continue;
                final boolean twoArgs = p[4].startsWith("(Ljava/lang/Object;I") || p[4].startsWith("(Ljava/lang/Object;Ljava");
                final boolean intArg = p[4].startsWith("(Ljava/lang/Object;I");
                final Runnable[] call = new Runnable[1];
                final MethodVisitor out = mv;
                call[0] = new Runnable() {
                    public void run() {
                        out.visitVarInsn(Opcodes.ALOAD, 0);
                        if (twoArgs) out.visitVarInsn(intArg ? Opcodes.ILOAD : Opcodes.ALOAD, 1);
                        out.visitMethodInsn(Opcodes.INVOKESTATIC, "mcshim/IndevLevels", p[3], p[4], false);
                    }
                };
                System.out.println("  patched " + cls + "." + n + d + " -> IndevLevels." + p[3]);
                if (p[2].equals("start")) {
                    return new MethodVisitor(Opcodes.ASM9, mv) {
                        public void visitCode() { super.visitCode(); call[0].run(); }
                        public void visitMaxs(int stack, int locals) { super.visitMaxs(Math.max(stack, 2), locals); }
                    };
                }
                return new MethodVisitor(Opcodes.ASM9, mv) {
                    public void visitInsn(int op) {
                        if (op == Opcodes.RETURN) call[0].run();
                        super.visitInsn(op);
                    }
                    public void visitMaxs(int stack, int locals) { super.visitMaxs(Math.max(stack, 2), locals); }
                };
            }
            return mv;
        }
    }

    /**
     * Alpha 1.1.2_01 only: bring back content the game has but never hands out
     * (mcshim.AlphaExtras): the Giant and the human "Monster" join the night
     * spawns, chainmail armour and sponges can turn up in dungeon chests, and
     * the title screen loses its Multiplayer button.
     */
    static final class AlphaPatches extends ClassVisitor {
        private String cls;
        AlphaPatches(ClassVisitor cv) { super(Opcodes.ASM9, cv); }
        public void visit(int v, int acc, String name, String sig, String sup, String[] itf) {
            cls = name;
            super.visit(v, acc, name, sig, sup, itf);
        }
        public MethodVisitor visitMethod(int acc, String n, String d, String sig, String[] ex) {
            MethodVisitor mv = super.visitMethod(acc, n, d, sig, ex);
            String m = cls + "." + n + d;
            if (m.equals("ia.<init>(Lnet/minecraft/client/Minecraft;)V")) {
                System.out.println("  patched " + m + " -> AlphaExtras.monsters");
                return new MethodVisitor(Opcodes.ASM9, mv) {
                    public void visitMethodInsn(int op, String owner, String name, String desc, boolean itf) {
                        // the monster spawner gets its class list: hand it the longer one
                        if (op == Opcodes.INVOKESPECIAL && owner.equals("k") && name.equals("<init>"))
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, "mcshim/AlphaExtras", "monsters", "([Ljava/lang/Class;)[Ljava/lang/Class;", false);
                        super.visitMethodInsn(op, owner, name, desc, itf);
                    }
                };
            }
            if (m.equals("cg.a(Ljava/util/Random;)Lev;")) {
                System.out.println("  patched " + m + " -> AlphaExtras.dungeonLoot");
                return new MethodVisitor(Opcodes.ASM9, mv) {
                    public void visitInsn(int op) {
                        if (op == Opcodes.ARETURN) {
                            super.visitVarInsn(Opcodes.ALOAD, 1);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, "mcshim/AlphaExtras", "dungeonLoot", "(Ljava/lang/Object;Ljava/util/Random;)Ljava/lang/Object;", false);
                            super.visitTypeInsn(Opcodes.CHECKCAST, "ev");
                        }
                        super.visitInsn(op);
                    }
                    public void visitMaxs(int stack, int locals) { super.visitMaxs(stack + 2, locals); }
                };
            }
            if (m.equals("cx.a()V")) {
                System.out.println("  patched " + m + " -> AlphaExtras.mainMenu");
                return new MethodVisitor(Opcodes.ASM9, mv) {
                    public void visitInsn(int op) {
                        if (op == Opcodes.RETURN) {
                            super.visitVarInsn(Opcodes.ALOAD, 0);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, "mcshim/AlphaExtras", "mainMenu", "(Ljava/lang/Object;)V", false);
                        }
                        super.visitInsn(op);
                    }
                    public void visitMaxs(int stack, int locals) { super.visitMaxs(Math.max(stack, 1), locals); }
                };
            }
            return mv;
        }
    }

    /**
     * The game object the shim hooks: net/minecraft/client/Minecraft when the
     * jar has it (Alpha), otherwise the Runnable in net/minecraft/client that
     * the applet constructs (Indev, where everything is obfuscated).
     */
    static String findMainClass(String jar) throws Exception {
        try (ZipFile in = new ZipFile(jar)) {
            if (in.getEntry("net/minecraft/client/Minecraft.class") != null) return "net/minecraft/client/Minecraft";
            for (Enumeration<? extends ZipEntry> e = in.entries(); e.hasMoreElements();) {
                ZipEntry en = e.nextElement();
                String n = en.getName();
                if (!n.startsWith("net/minecraft/client/") || !n.endsWith(".class")) continue;
                ClassReader cr = new ClassReader(in.getInputStream(en).readAllBytes());
                if (!java.util.Arrays.asList(cr.getInterfaces()).contains("java/lang/Runnable")) continue;
                final boolean[] hit = {false};
                cr.accept(new ClassVisitor(Opcodes.ASM9) {
                    public MethodVisitor visitMethod(int acc, String mn, String d, String sig, String[] ex) {
                        if (mn.equals("<init>") && d.contains("Lnet/minecraft/client/MinecraftApplet;")) hit[0] = true;
                        return null;
                    }
                }, ClassReader.SKIP_CODE);
                if (hit[0]) return n.substring(0, n.length() - 6);
            }
        }
        throw new IllegalStateException("no Minecraft main class found in " + jar);
    }

    /**
     * The version's name, from the window title the game sets ("Minecraft Minecraft
     * Alpha v1.1.2_01" -> "Alpha v1.1.2_01"). Indev's title has no date, so a
     * yyyymmdd in the jar's file name is added ("Indev 20100223").
     */
    static String versionLabel(String jar, String mainClass) throws Exception {
        String label = null;
        try (ZipFile in = new ZipFile(jar)) {
            ClassNode cn = new ClassNode();
            new ClassReader(in.getInputStream(in.getEntry(mainClass + ".class")).readAllBytes()).accept(cn, 0);
            for (MethodNode m : cn.methods)
                for (AbstractInsnNode i : m.instructions)
                    if (i instanceof LdcInsnNode && ((LdcInsnNode) i).cst instanceof String
                            && ((String) ((LdcInsnNode) i).cst).startsWith("Minecraft Minecraft "))
                        label = ((String) ((LdcInsnNode) i).cst).substring("Minecraft Minecraft ".length());
        }
        if (label == null) label = new File(jar).getName().replaceAll("\\.jar$", "");
        java.util.regex.Matcher d = java.util.regex.Pattern.compile("(\\d{8})").matcher(new File(jar).getName());
        if (!label.matches(".*\\d.*") && d.find()) label += " " + d.group(1);
        return label.trim();
    }

    public static void main(String[] a) throws Exception {
        Remapper r = new Remapper() { public String map(String n) { return Remap.map(n); } };
        int classes = 0, res = 0;
        String hook = findMainClass(a[0]);
        boolean alpha112 = versionLabel(a[0], hook).equals("Alpha v1.1.2_01");
        System.out.println("main game class: " + hook);
        try (ZipFile in = new ZipFile(a[0]);
             ZipOutputStream outC = new ZipOutputStream(new FileOutputStream(a[1]));
             ZipOutputStream outR = new ZipOutputStream(new FileOutputStream(a[2]))) {
            for (Enumeration<? extends ZipEntry> e = in.entries(); e.hasMoreElements();) {
                ZipEntry en = e.nextElement();
                String name = en.getName();
                if (en.isDirectory() || name.startsWith("META-INF/")) continue;
                byte[] data = in.getInputStream(en).readAllBytes();
                if (name.endsWith(".class")) {
                    ClassReader cr = new ClassReader(data);
                    ClassWriter cw = new ClassWriter(0);
                    ClassVisitor cv = new ClassRemapper(cw, r);
                    if (name.equals(hook + ".class")) cv = new HookMinecraft(cv);
                    if (hook.equals("net/minecraft/client/d")) cv = new IndevPatches(cv);
                    if (alpha112) cv = new AlphaPatches(cv);
                    cv = new SafeSorts(cv);
                    cr.accept(cv, 0);
                    outC.putNextEntry(new ZipEntry(name));
                    outC.write(cw.toByteArray());
                    classes++;
                } else {
                    outR.putNextEntry(new ZipEntry(name));
                    outR.write(data);
                    res++;
                }
            }
        }
        System.out.println("remapped " + classes + " classes, " + res + " resources");
        if (a.length > 3) {
            String label = versionLabel(a[0], hook);
            try (Writer w = new OutputStreamWriter(new FileOutputStream(a[3]), "UTF-8")) { w.write(label); }
            System.out.println("version: " + label);
        }
    }
}
