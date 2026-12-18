package dev.junran.gunworkshop.client;

import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.client.gui.screens.Screen;

/** The optional creator supplies editor entry points during client setup. */
public final class PackAuthoring {
    @FunctionalInterface
    public interface GunEditor {
        void open(Screen parent,String id,String title);
    }

    public record Editors(Consumer<Screen> home,GunEditor importedGun,GunEditor importedMotion) {
        public Editors {
            Objects.requireNonNull(home);
            Objects.requireNonNull(importedGun);
            Objects.requireNonNull(importedMotion);
        }
    }

    private static Editors editors;
    private PackAuthoring() {}

    public static void register(Editors next) {
        if(editors!=null)throw new IllegalStateException("A gun pack creator is already registered");
        editors=Objects.requireNonNull(next);
    }

    static Editors editors(){return editors;}
}
