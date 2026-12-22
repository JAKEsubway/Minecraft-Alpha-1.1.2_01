package mcdesk;

import mcshim.Platform;
import mcshim.lwjgl.input.Keyboard;
import mcshim.lwjgl.input.Mouse;

/** Boots the remapped game on the shim and drives it with scripted input. */
public class TestMain {
    static DesktopPlatform p;

    public static void main(String[] args) throws Exception {
        p = new DesktopPlatform(854, 480);
        Platform.INSTANCE = p;
        System.setProperty("user.home", args.length > 0 ? args[0] : "/tmp/mchome");
        new java.io.File(System.getProperty("user.home")).mkdirs();
        mcshim.Hooks.setFrameListener(new mcshim.Hooks.FrameListener() {   // same per-frame hook as the Android app
            public void onFrame() { mcshim.ui.GuiTouch.dedupeButtons(); mcshim.ui.GuiTouch.nudgeFirstMusic(); }
        });
        ClassLoader gameLoader = TestMain.class.getClassLoader();
        String sep = System.getenv("MCDESK_GAME_PATH");
        if (sep != null) {   // like the phone: the game in its own class loader, the shim in the parent
            String[] parts = sep.split(java.io.File.pathSeparator);
            java.net.URL[] urls = new java.net.URL[parts.length];
            for (int i = 0; i < parts.length; i++) urls[i] = new java.io.File(parts[i]).toURI().toURL();
            gameLoader = new java.net.URLClassLoader(urls, TestMain.class.getClassLoader());
            System.out.println("game in its own class loader");
        }
        mcshim.Launch.start(gameLoader, "Tester");
        Thread.sleep(500);
        String script = args.length > 1 ? args[1] : "";
        for (String step : script.split(";")) {
            step = step.trim();
            if (step.isEmpty()) continue;
            String[] t = step.split(" ");
            switch (t[0]) {
                case "wait": waitFrames(Integer.parseInt(t[1])); break;
                case "sleep": Thread.sleep(Long.parseLong(t[1])); break;
                case "shot": p.screenshotPath = t[1]; waitFrames(2); break;
                case "findpig": {
                    p.pinkRequest = true; waitFrames(2);
                    int[] k = p.pink;
                    System.out.println(k == null ? "pig not on screen" : "pig on screen x " + k[0] + ".." + k[2] + " y " + k[1] + ".." + k[3] + " centre " + k[4] + "," + k[5]);
                    pigBox = k;
                    break;
                }
                case "tappig": { // tap the pig's centre, or beside it: "tappig right 25"
                    int[] k = pigBox;
                    if (k == null) { System.out.println("tappig: no pig"); break; }
                    int x = k[4], y = k[5];
                    if (t.length > 2 && t[1].equals("right")) x = k[2] + Integer.parseInt(t[2]);
                    if (t.length > 2 && t[1].equals("above")) { y = k[1] - Integer.parseInt(t[2]); }
                    game(new String[] {"taplook", String.valueOf(x), String.valueOf(y)});
                    break;
                }
                case "file": p.nextFile = t.length > 1 ? t[1] : null; break;
                case "click": click(Integer.parseInt(t[1]), Integer.parseInt(t[2])); break;
                case "move": Mouse.injectMove(Integer.parseInt(t[1]), p.h - 1 - Integer.parseInt(t[2])); waitFrames(2); break;
                case "key": Keyboard.tap(Integer.parseInt(t[1]), (char) 0); break;
                case "type": for (char ch : t[1].toCharArray()) { Keyboard.tap(0, ch); Thread.sleep(60); } break;
                case "hold": Keyboard.inject(Integer.parseInt(t[1]), true, (char) 0); break;
                case "release": Keyboard.inject(Integer.parseInt(t[1]), false, (char) 0); break;
                case "look": Mouse.injectDelta(Float.parseFloat(t[1]), Float.parseFloat(t[2])); break;
                case "mdown": Mouse.injectButton(Integer.parseInt(t[1]), true); break;
                case "mup": Mouse.injectButton(Integer.parseInt(t[1]), false); break;
                case "fields": case "mp": case "setname": case "give": case "craft": case "dump": case "counts": case "screen": case "kind": case "tapgui": case "closebtn": case "music": case "aim": case "turn": case "pig": case "summon": case "spawnlist": case "loot": case "pigstat": case "taplook": case "inv": case "tap": case "equip": case "unequip": game(t); break;
            }
            if (p.crashText != null) break;
        }
        System.out.println("frames=" + p.frames + " crashed=" + (p.crashText != null));
        Runtime.getRuntime().halt(p.crashText != null ? 2 : 0);
    }

    /** Run a crafting command on the game thread and wait for it. */
    static void game(final String[] t) throws Exception {
        final Object done = new Object();
        final boolean[] fin = {false};
        mcshim.Hooks.runOnGameThread(new Runnable() {
            public void run() {
                try {
                    if (t[0].equals("give")) {
                        System.out.println("give " + t[1] + " x" + t[2] + " -> " + mcshim.craft.Crafting.give(Integer.parseInt(t[1]), Integer.parseInt(t[2]), 0));
                    } else if (t[0].equals("craft")) {
                        int out = Integer.parseInt(t[1]);
                        for (mcshim.craft.Crafting.Recipe r : mcshim.craft.Crafting.recipes()) {
                            if (r.outId == out) { System.out.println("craft " + out + " -> " + mcshim.craft.Crafting.craft(r)); break; }
                        }
                    } else if (t[0].equals("counts")) {
                        System.out.println("counts " + mcshim.craft.Crafting.counts());
                    } else if (t[0].equals("pig")) {
                        // spawn a pig 2.5 blocks in front of the player and look at it
                        Object mc = mcshim.Hooks.minecraft;
                        Class<?> mcC = mc.getClass().getSuperclass();
                        Object world = field(mcC, "e").get(mc), player = field(mcC, "g").get(mc);
                        Class<?> ent = Class.forName("kh");
                        double px = field(ent, "ak").getDouble(player), py = field(ent, "al").getDouble(player), pz = field(ent, "am").getDouble(player);
                        float yaw = field(ent, "aq").getFloat(player);
                        double dx = -Math.sin(Math.toRadians(yaw)), dz = Math.cos(Math.toRadians(yaw));
                        pig = Class.forName("mv").getConstructor(Class.forName("cn")).newInstance(world);
                        ent.getMethod("c", double.class, double.class, double.class, float.class, float.class)
                           .invoke(pig, px + dx * 2.5, py - 1.62, pz + dz * 2.5, yaw, 0f);
                        System.out.println("spawned pig: " + world.getClass().getMethod("a", ent).invoke(world, pig));
                        field(ent, "ar").setFloat(player, 22f);
                        field(ent, "aq").setFloat(player, yaw);
                    } else if (t[0].equals("summon")) {
                        // summon <class> <distance>: a mob of that class in front of the player
                        Object mc = mcshim.Hooks.minecraft;
                        Class<?> mcC = mc.getClass().getSuperclass();
                        Object world = field(mcC, "e").get(mc), player = field(mcC, "g").get(mc);
                        Class<?> ent = Class.forName("kh");
                        double px = field(ent, "ak").getDouble(player), py = field(ent, "al").getDouble(player), pz = field(ent, "am").getDouble(player);
                        float yaw = field(ent, "aq").getFloat(player);
                        double dist = Double.parseDouble(t[2]);
                        double dx = -Math.sin(Math.toRadians(yaw)), dz = Math.cos(Math.toRadians(yaw));
                        Object mob = Class.forName(t[1]).getConstructor(Class.forName("cn")).newInstance(world);
                        ent.getMethod("c", double.class, double.class, double.class, float.class, float.class)
                           .invoke(mob, px + dx * dist, py - 1.62, pz + dz * dist, yaw + 180, 0f);
                        System.out.println("summoned " + t[1] + ": " + world.getClass().getMethod("a", ent).invoke(world, mob));
                        field(ent, "ar").setFloat(player, t.length > 3 ? Float.parseFloat(t[3]) : -10f);
                    } else if (t[0].equals("spawnlist")) {
                        // the monster spawner's class list (survival controller ia, field j -> az)
                        Object mc = mcshim.Hooks.minecraft;
                        Object ctl = field(mc.getClass().getSuperclass(), "b").get(mc);
                        StringBuilder sb = new StringBuilder("spawnlist " + ctl.getClass().getName() + ":");
                        for (java.lang.reflect.Field f : Class.forName("az").getDeclaredFields()) {
                            if (f.getType() == Class[].class) {
                                f.setAccessible(true);
                                java.util.Map<String, Integer> n = new java.util.TreeMap<String, Integer>();
                                for (Class<?> c : (Class<?>[]) f.get(field(ctl.getClass(), "j").get(ctl)))
                                    n.put(c.getName(), n.containsKey(c.getName()) ? n.get(c.getName()) + 1 : 1);
                                sb.append(' ').append(n);
                            }
                        }
                        System.out.println(sb);
                    } else if (t[0].equals("loot")) {
                        // roll the dungeon chest loot N times and count item ids
                        Object gen = Class.forName("cg").newInstance();
                        java.lang.reflect.Method m = Class.forName("cg").getDeclaredMethod("a", java.util.Random.class);
                        m.setAccessible(true);
                        java.util.Random r = new java.util.Random(1);
                        java.util.Map<Integer, Integer> n = new java.util.TreeMap<Integer, Integer>();
                        int N = Integer.parseInt(t[1]);
                        for (int i = 0; i < N; i++) {
                            Object st = m.invoke(gen, r);
                            int id = st == null ? -1 : field(st.getClass(), "c").getInt(st);
                            n.put(id, n.containsKey(id) ? n.get(id) + 1 : 1);
                        }
                        System.out.println("loot " + n);
                    } else if (t[0].equals("pigstat")) {
                        StringBuilder b = new StringBuilder("pig ints:");
                        for (Class<?> c = pig.getClass(); c != Object.class; c = c.getSuperclass())
                            for (java.lang.reflect.Field f : c.getDeclaredFields())
                                if (f.getType() == int.class && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) { f.setAccessible(true); b.append(' ').append(c.getName()).append('.').append(f.getName()).append('=').append(f.getInt(pig)); }
                        System.out.println(b);
                    } else if (t[0].equals("fields")) {
                        // fields <mc field>: float fields of that object (any version)
                        Object mc = mcshim.Hooks.minecraft;
                        Class<?> k = mc.getClass();
                        java.lang.reflect.Field fo = null;
                        for (; k != null && fo == null; k = k.getSuperclass()) try { fo = k.getDeclaredField(t[1]); } catch (NoSuchFieldException e) {}
                        fo.setAccessible(true);
                        Object o = fo.get(mc);
                        StringBuilder sb = new StringBuilder("fields " + t[1] + ":");
                        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass())
                            for (java.lang.reflect.Field f : c.getDeclaredFields())
                                if (f.getType() == float.class && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                                    f.setAccessible(true);
                                    sb.append(' ').append(f.getName()).append('=').append(String.format("%.1f", f.getFloat(o)));
                                }
                        System.out.println(sb);
                    } else if (t[0].equals("mp")) {
                        System.out.println("multiplayer screen=" + mcshim.ui.GuiTouch.multiplayerScreen());
                        if (t.length > 1) { mcshim.ui.GuiTouch.leaveMultiplayer(); System.out.println("left -> multiplayer screen=" + mcshim.ui.GuiTouch.multiplayerScreen()); }
                    } else if (t[0].equals("setname")) {
                        mcshim.ui.GuiTouch.setPlayerName(t[1]);
                        Object mc = mcshim.Hooks.minecraft;
                        Object ses = field(mc.getClass().getSuperclass(), "i").get(mc);
                        System.out.println("session name=" + field(ses.getClass(), "b").get(ses));
                    } else if (t[0].equals("taplook")) {
                        // same decision the phone makes on a quick tap in the world (split controls:
                        // whatever the crosshair is on, wherever the finger is)
                        int b = mcshim.ui.GuiTouch.aimingAtEntity() ? 0 : 1;
                        Mouse.injectButton(b, true); Mouse.injectButton(b, false);
                        System.out.println("taplook -> " + (b == 0 ? "attack" : "use/place"));
                    } else if (t[0].equals("turn")) {
                        // turn the player's view by yaw/pitch degrees (to aim beside the pig)
                        Object pl = field(mcshim.Hooks.minecraft.getClass().getSuperclass(), "g").get(mcshim.Hooks.minecraft);
                        Class<?> ent = Class.forName("kh");
                        field(ent, "aq").setFloat(pl, field(ent, "aq").getFloat(pl) + Float.parseFloat(t[1]));
                        field(ent, "ar").setFloat(pl, field(ent, "ar").getFloat(pl) + Float.parseFloat(t[2]));
                    } else if (t[0].equals("aim")) {
                        System.out.println("aim entity=" + mcshim.ui.GuiTouch.aimingAtEntity());
                    } else if (t[0].equals("music")) {
                        // start background music now instead of after the game's long random delay
                        java.lang.reflect.Field fa = mcshim.Hooks.minecraft.getClass().getSuperclass().getDeclaredField("A");
                        fa.setAccessible(true);
                        Object snd = fa.get(mcshim.Hooks.minecraft);
                        java.lang.reflect.Field fi = snd.getClass().getDeclaredField("i");
                        fi.setAccessible(true);
                        fi.setInt(snd, 0);
                        System.out.println("music countdown set to 0");
                    } else if (t[0].equals("closebtn")) {
                        int[] r = mcshim.ui.GuiTouch.closeButton(p.w, p.h);
                        System.out.println("closebtn " + (r == null ? "none" : r[0] + "," + r[1] + " - " + r[2] + "," + r[3]));
                    } else if (t[0].equals("kind")) {
                        System.out.println("kind " + mcshim.ui.GuiTouch.kind());
                    } else if (t[0].equals("tapgui")) {
                        // like a phone tap in an inventory screen: x y (window pixels, from top) [long]
                        int x = Integer.parseInt(t[1]), y = Integer.parseInt(t[2]);
                        boolean lng = t.length > 3;
                        int[] plan = mcshim.ui.GuiTouch.planTap(x, y, p.w, p.h, lng);
                        System.out.println("tapgui " + x + "," + y + (lng ? " long" : "") + " -> " + (plan == null ? "ignored" : "button " + plan[0] + " at " + plan[1] + "," + plan[2]));
                        if (plan != null) { Mouse.injectMove(plan[1], p.h - 1 - plan[2]); Mouse.injectButton(plan[0], true); Mouse.injectButton(plan[0], false); }
                    } else if (t[0].equals("inv") || t[0].equals("tap") || t[0].equals("equip") || t[0].equals("unequip")) {
                        if (t[0].equals("tap")) mcshim.craft.Crafting.tapSlot(Integer.parseInt(t[1]));
                        if (t[0].equals("equip")) System.out.println("equip -> " + mcshim.craft.Crafting.equip(Integer.parseInt(t[1])));
                        if (t[0].equals("unequip")) System.out.println("unequip -> " + mcshim.craft.Crafting.unequip(Integer.parseInt(t[1])));
                        mcshim.craft.Crafting.InvSnap s = mcshim.craft.Crafting.inventory();
                        StringBuilder b = new StringBuilder("inv cur=" + s.current + " armor=");
                        for (int i = 0; i < 4; i++) b.append(s.aId[i]).append(',');
                        b.append(" slots=");
                        for (int i = 0; i < 36; i++) if (s.id[i] > 0) b.append(i).append(':').append(s.id[i]).append('x').append(s.count[i]).append(s.armorType[i] >= 0 ? "(A" + s.armorType[i] + ")" : "").append(' ');
                        System.out.println(b);
                    } else if (t[0].equals("screen")) {
                        System.out.println("screen " + mcshim.craft.Crafting.currentScreen());
                    } else {
                        System.out.println("available=" + mcshim.craft.Crafting.isAvailable() + " err=" + mcshim.craft.Crafting.error());
                        for (mcshim.craft.Crafting.Recipe r : mcshim.craft.Crafting.recipes()) {
                            mcshim.craft.Crafting.Icon ic = mcshim.craft.Crafting.icon(r.outId, r.outDamage);
                            System.out.println("R " + r.outId + " x" + r.outCount + " " + r.w + "x" + r.h + " needs=" + r.needs
                                + " icon=" + ic.index + (ic.terrain ? "T" : "I") + (ic.block3d ? " cube " + ic.top + "/" + ic.side + "/" + ic.front : ""));
                        }
                    }
                } catch (Throwable e) { e.printStackTrace(); }
                synchronized (done) { fin[0] = true; done.notifyAll(); }
            }
        });
        synchronized (done) { long end = System.currentTimeMillis() + 30000; while (!fin[0] && System.currentTimeMillis() < end) done.wait(500); }
    }

    static Object pig;
    static int[] pigBox;

    static java.lang.reflect.Field field(Class<?> c, String n) throws Exception {
        java.lang.reflect.Field f = c.getDeclaredField(n);
        f.setAccessible(true);
        return f;
    }

    /** Click at window pixel (x from left, y from top). */
    static void click(int x, int y) throws Exception {
        Mouse.injectMove(x, p.h - 1 - y);
        waitFrames(2);
        Mouse.injectButton(0, true);
        waitFrames(2);
        Mouse.injectButton(0, false);
        waitFrames(2);
    }

    static void waitFrames(int n) throws Exception {
        int target = p.frames + n;
        long dead = System.currentTimeMillis() + 120000;
        while (p.frames < target && System.currentTimeMillis() < dead && p.crashText == null) Thread.sleep(10);
    }
}
