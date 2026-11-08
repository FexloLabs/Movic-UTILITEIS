package me.flashyreese.mods.sodiumextra.compat;

import java.util.Properties;

public final class AuraSettingsProbe {
    public static void main(String[] args) {
        check(AutoSwapFeature.Kind.TOTEM.matches(true, false, "Тотем бессмертия"), "plain totem classification");
        check(!AutoSwapFeature.Kind.TALISMAN.matches(true, false, "Тотем бессмертия"), "plain totem is not talisman");
        check(AutoSwapFeature.Kind.TALISMAN.matches(true, true, "Талисман"), "talisman classification");
        check(!AutoSwapFeature.Kind.TOTEM.matches(true, true, "Талисман"), "talisman is not plain totem");
        check(AutoSwapFeature.Kind.SPHERE.matches(false, true, "Сфера силы"), "sphere classification");
        check(!AutoSwapFeature.Kind.SPHERE.matches(true, true, "Сфера"), "totem cannot match sphere");
        Properties swap = new Properties();
        AutoSwapSettings.read(swap);
        check(AutoSwapFeature.from == AutoSwapFeature.Kind.TALISMAN && AutoSwapFeature.to == AutoSwapFeature.Kind.TOTEM
                && AutoSwapFeature.swapKey == -1, "autoswap defaults");
        swap.setProperty("autoswap.from", "SPHERE"); swap.setProperty("autoswap.to", "TALISMAN"); swap.setProperty("autoswap.key", "71");
        AutoSwapSettings.read(swap); Properties savedSwap = new Properties(); AutoSwapSettings.write(savedSwap);
        check(savedSwap.equals(swap), "autoswap round trip");
        swap.setProperty("autoswap.from", "bad"); swap.setProperty("autoswap.to", "bad"); swap.setProperty("autoswap.key", "999999");
        AutoSwapSettings.read(swap);
        check(AutoSwapFeature.from == AutoSwapFeature.Kind.TALISMAN && AutoSwapFeature.to == AutoSwapFeature.Kind.TOTEM
                && AutoSwapFeature.swapKey == -1, "autoswap invalid config fallback");
        for (var style : TestAura2Rotation.AimStyle.values()) {
            Properties profile = new Properties();
            profile.setProperty("testaura2.aimStyle", style.name());
            profile.setProperty("testsilent.aimStyle", "SLOW");
            TestAura2Settings.read(profile);
            TestSilentAuraSettings.read(profile);
            Properties saved = new Properties();
            TestAura2Settings.write(saved);
            TestSilentAuraSettings.write(saved);
            check(style.name().equals(saved.getProperty("testaura2.aimStyle")), "aim style round trip");
            check("SLOW".equals(saved.getProperty("testsilent.aimStyle")), "independent silent style");
        }
        for (String value : new String[]{"", "invalid"}) {
            Properties profile = new Properties();
            if (!value.isEmpty()) {
                profile.setProperty("testaura2.aimStyle", value);
                profile.setProperty("testsilent.aimStyle", value);
            }
            TestAura2Settings.read(profile);
            TestSilentAuraSettings.read(profile);
            check(TestAura2Settings.aimStyle == TestAura2Rotation.AimStyle.NORMAL, "normal default");
            check(TestSilentAuraSettings.aimStyle == TestAura2Rotation.AimStyle.NORMAL, "silent normal default");
        }
        Properties input = new Properties();
        input.setProperty("testaura.mode", "WTAP");
        input.setProperty("testaura.targets", "1");
        input.setProperty("testaura2.mode", "CRITICALS");
        input.setProperty("testaura2.targets", "511");
        TestAuraSettings.read(input);
        TestAura2Settings.read(input);
        check(TestAuraSettings.mode == TestAuraSettings.Mode.WTAP, "original mode retained");
        check(TestAura2Settings.mode == TestAura2Settings.Mode.CRITICALS, "independent second mode");
        for (var target : TestAura2Settings.Target.values()) check(TestAura2Settings.selected(target), "target " + target);
        check(!TestAuraSettings.selected(TestAuraSettings.Target.FRIENDS), "original targets unaffected");
        Properties output = new Properties();
        TestAuraSettings.write(output); TestAura2Settings.write(output);
        check("1".equals(output.getProperty("testaura.targets")), "first profile round trip");
        check("511".equals(output.getProperty("testaura2.targets")), "second profile round trip");
        input.setProperty("testaura2.mode", "INVALID"); input.setProperty("testaura2.targets", "bad");
        TestAura2Settings.read(input);
        check(TestAura2Settings.mode == TestAura2Settings.Mode.SMART, "invalid mode fallback");
        check(TestAura2Settings.selected(TestAura2Settings.Target.PLAYERS)
                && TestAura2Settings.selected(TestAura2Settings.Target.NAKED)
                && !TestAura2Settings.selected(TestAura2Settings.Target.FRIENDS), "invalid targets fallback");
        TestSilentAuraSettings.read(new Properties());
        check(TestSilentAuraSettings.detectionRange == 3.6, "legacy profile detection range");
        input.setProperty("testaura2.attackType", "HIT_PLAYER");
        input.setProperty("testsilent.attackType", "HIT_PLAYER");
        TestAura2Settings.read(input);
        TestSilentAuraSettings.read(input);
        check(TestAura2Settings.attackType == TestAura2Settings.AttackType.LEFT_MOUSE, "old HitPlayer uses mouse input");
        check(TestSilentAuraSettings.attackType == TestSilentAuraSettings.AttackType.LEFT_MOUSE, "old silent HitPlayer uses mouse input");
        input.setProperty("testsilent.detectionRange", "6.4");
        TestSilentAuraSettings.read(input);
        TestSilentAuraSettings.write(output);
        check("6.4".equals(output.getProperty("testsilent.detectionRange")), "detection range round trip");
        for (String invalid : new String[]{"NaN", "Infinity", "bad"}) {
            input.setProperty("testsilent.detectionRange", invalid);
            TestSilentAuraSettings.read(input);
            check(TestSilentAuraSettings.detectionRange == 3.6, "invalid range " + invalid);
        }
        input.setProperty("testsilent.detectionRange", "100");
        TestSilentAuraSettings.read(input);
        check(TestSilentAuraSettings.detectionRange == 8.0, "upper range limit");
        input.setProperty("testsilent.detectionRange", "-1");
        TestSilentAuraSettings.read(input);
        check(TestSilentAuraSettings.detectionRange == 1.0, "lower range limit");
        System.out.println("Aura settings probe: profiles, targets, detection range and invalid-value fallbacks passed");
    }
    private static void check(boolean value, String description) {
        if (!value) throw new AssertionError(description);
    }
}
