package dev.novacain.arc.sidekey.prefs;

/** The result of an explicit learning request, stored in a single preference. */
public record SideKeyBinding(int boot, long deadline, int keyCode, int scanCode) {
    public static final String PREF_KEY = "learned_binding";
    public static final String POLICY_BOOT_KEY = "policy_boot";
    public static final int GALAGA_SCAN_CODE = 250;

    public static SideKeyBinding parse(String value) {
        if (value == null) return null;
        String[] parts = value.split(":", -1);
        if (parts.length != 4) return null;
        try {
            var binding = new SideKeyBinding(
                    Integer.parseInt(parts[0]), Long.parseLong(parts[1]),
                    Integer.parseInt(parts[2]), Integer.parseInt(parts[3])
            );
            return binding.boot >= 0 && binding.deadline > 0
                    && binding.scanCode == GALAGA_SCAN_CODE
                    && SideKeyConfig.bindable(binding.keyCode, binding.scanCode, 0)
                    ? binding : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public String encode() {
        return boot + ":" + deadline + ":" + keyCode + ":" + scanCode;
    }

    public boolean fulfills(int requestBoot, long requestDeadline) {
        return boot == requestBoot && deadline == requestDeadline;
    }
}
