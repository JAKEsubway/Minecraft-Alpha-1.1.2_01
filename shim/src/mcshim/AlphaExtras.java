package mcshim;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Content Alpha 1.1.2_01 has but never gives the player, brought back.
 * Called by the game through patches made by tools/Remap.java (AlphaPatches).
 * Obfuscated names are Alpha 1.1.2_01's.
 */
public final class AlphaExtras {
    private AlphaExtras() {}

    // item / block ids
    private static final int[] CHAINMAIL = {302, 303, 304, 305}; // helmet, chestplate, leggings, boots
    private static final int SPONGE = 19;

    /**
     * The night spawner's monster list (zombie, skeleton, creeper, spider, slime),
     * plus the human "Monster" and the Giant, both registered but never spawned.
     * The spawner picks a class uniformly, so the old ones are listed four times:
     * Monster comes up about 1 in 11, the Giant 1 in 23 (and it needs a lot of
     * open space to fit, so it stays rare).
     */
    public static Class<?>[] monsters(Class<?>[] original) {
        try {
            ClassLoader cl = original[0].getClassLoader();
            Class<?> human = Class.forName("dq", false, cl), giant = Class.forName("hl", false, cl);
            List<Class<?>> out = new ArrayList<Class<?>>();
            for (int i = 0; i < 4; i++) for (Class<?> c : original) out.add(c);
            out.add(human);
            out.add(human);
            out.add(giant);
            return out.toArray(new Class<?>[0]);
        } catch (Throwable t) {
            Platform.get().log("extra monsters: " + t);
            return original;
        }
    }

    /**
     * One dungeon chest roll. Now and then it becomes a piece of chainmail armour
     * (its only recipe needs fire, which no player can pick up) or a sponge
     * (no way to get one at all).
     */
    public static Object dungeonLoot(Object stack, Random r) {
        try {
            int roll = r.nextInt(100);
            int id;
            if (roll < 6) id = CHAINMAIL[r.nextInt(CHAINMAIL.length)];
            else if (roll < 9) id = SPONGE;
            else return stack;
            Object game = Hooks.minecraft;
            ClassLoader cl = game != null ? game.getClass().getClassLoader() : AlphaExtras.class.getClassLoader();
            Class<?> itemStack = Class.forName("ev", false, cl);
            return itemStack.getConstructor(int.class, int.class).newInstance(id, id == SPONGE ? 1 + r.nextInt(3) : 1);
        } catch (Throwable t) {
            Platform.get().log("dungeon loot: " + t);
            return stack;
        }
    }

    /** Title screen built: take out Multiplayer (id 2) and close the gap. */
    @SuppressWarnings("unchecked")
    public static void mainMenu(Object screen) {
        try {
            Field lf = field(screen.getClass(), "e");
            List<Object> buttons = (List<Object>) lf.get(screen);
            int removedY = Integer.MIN_VALUE;
            for (int i = 0; i < buttons.size(); i++) {
                Object b = buttons.get(i);
                if (field(b.getClass(), "f").getInt(b) == 2) {
                    removedY = field(b.getClass(), "d").getInt(b);
                    buttons.remove(i);
                    break;
                }
            }
            if (removedY == Integer.MIN_VALUE) return;
            for (Object b : buttons) {
                Field y = field(b.getClass(), "d");
                if (y.getInt(b) > removedY) y.setInt(b, y.getInt(b) - 24);
            }
        } catch (Throwable t) {
            Platform.get().log("main menu: " + t);
        }
    }

    private static Field field(Class<?> c, String n) throws Exception {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            try {
                Field f = k.getDeclaredField(n);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException next) {}
        }
        throw new NoSuchFieldException(n);
    }
}
