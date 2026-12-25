package com.privatevault.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

/** Android solo permite elegir entre iconos y nombres declarados en el manifiesto. */
final class IconSwitcher {
    static final String[] LABELS = {"Utilidades", "Calculadora (clara)", "Calculadora (oscura, «Calc»)",
            "Notas (claro)", "Notas (oscuro, «Bloc»)"};
    private static final String[] ALIASES = {"IconDefault", "IconCalc", "IconCalcDark", "IconNotes", "IconNotesDark"};

    private IconSwitcher() {}

    static void apply(Context c, int chosen) {
        set(c, chosen, true); // activar antes de desactivar: siempre queda un icono
        for (int i = 0; i < ALIASES.length; i++) if (i != chosen) set(c, i, false);
    }

    private static void set(Context c, int i, boolean on) {
        c.getPackageManager().setComponentEnabledSetting(
                new ComponentName(c, c.getPackageName() + "." + ALIASES[i]),
                on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
    }
}
