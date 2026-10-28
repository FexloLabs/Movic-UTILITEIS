package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ProfileStorageIo {
    private static final AtomicBoolean DIALOG_OPEN = new AtomicBoolean(false);

    private ProfileStorageIo() {}

    public static void saveWithDialog(Runnable onSuccess) {
        if (StrVault.isTampered() || !DIALOG_OPEN.compareAndSet(false, true)) return;
        Thread t = new Thread(() -> {
            try {
                String path = chooseFileNative(true);
                if (path != null && !path.trim().isEmpty()) {
                    File out = new File(path.trim());
                    Properties props = RenderConfiguration.buildConfigProperties();
                    try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                        props.store(baos, null);
                        byte[] encrypted = StrVault.cipherBytes(baos.toByteArray());
                        Files.write(out.toPath(), encrypted);
                        if (onSuccess != null) {
                            MinecraftClient mc = MinecraftClient.getInstance();
                            if (mc != null) mc.execute(onSuccess);
                        }
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                DIALOG_OPEN.set(false);
            }
        }, "Sodium-IO-Worker");
        t.setDaemon(true);
        t.start();
    }

    public static void loadWithDialog(Runnable onSuccess) {
        if (StrVault.isTampered() || !DIALOG_OPEN.compareAndSet(false, true)) return;
        Thread t = new Thread(() -> {
            try {
                String path = chooseFileNative(false);
                if (path != null && !path.trim().isEmpty()) {
                    File in = new File(path.trim());
                    if (in.isFile() && in.exists()) {
                        byte[] raw = Files.readAllBytes(in.toPath());
                        byte[] decrypted = StrVault.cipherBytes(raw);
                        Properties props = new Properties();
                        props.load(new ByteArrayInputStream(decrypted));
                        if (props.isEmpty() || (props.getProperty("r") == null && props.getProperty("m0.e") == null)) {
                            props.clear();
                            props.load(new ByteArrayInputStream(raw));
                        }
                        MinecraftClient mc = MinecraftClient.getInstance();
                        if (mc != null) {
                            mc.execute(() -> {
                                RenderConfiguration.applyConfigProperties(props, true);
                                RenderConfiguration.save();
                                if (onSuccess != null) onSuccess.run();
                            });
                        }
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                DIALOG_OPEN.set(false);
            }
        }, "Sodium-IO-Worker");
        t.setDaemon(true);
        t.start();
    }

    private static String chooseFileNative(boolean saveMode) {
        try {
            Class<?> tfd = Class.forName(StrVault.TFD_CLS());
            Class<?> ptrBufCls = Class.forName(StrVault.PTR_BUF());
            if (saveMode) {
                Method m = tfd.getMethod(StrVault.TFD_SAVE(), CharSequence.class, CharSequence.class,
                        ptrBufCls, CharSequence.class);
                Object res = m.invoke(null, StrVault.SAVE_CFG_BTN(), StrVault.DEF_CFG(), null, StrVault.CFG_FLT());
                return res != null ? res.toString() : null;
            } else {
                Method m = tfd.getMethod(StrVault.TFD_OPEN(), CharSequence.class, CharSequence.class,
                        ptrBufCls, CharSequence.class, boolean.class);
                Object res = m.invoke(null, StrVault.LOAD_CFG_BTN(), "", null, StrVault.CFG_FLT(), false);
                return res != null ? res.toString() : null;
            }
        } catch (Throwable ignored) {
        }

        try {
            String psCmd = saveMode ? StrVault.PS_SAVE() : StrVault.PS_OPEN();
            Process p = new ProcessBuilder("powershell", "-NoProfile", "-STA", "-WindowStyle", "Hidden", "-Command", psCmd)
                    .redirectErrorStream(true)
                    .start();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                String lastLine = null;
                while ((line = br.readLine()) != null) {
                    if (!line.trim().isEmpty()) {
                        lastLine = line.trim();
                    }
                }
                p.waitFor();
                return lastLine;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
