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

public final class FeatureProfileStorage {
    private static final AtomicBoolean DIALOG_OPEN = new AtomicBoolean(false);
    private static volatile Thread activeWorker;

    private FeatureProfileStorage() {}

    static void shutdownForPanic() {
        Thread worker = activeWorker;
        if (worker != null) worker.interrupt();
    }

    static void awaitStopped() throws InterruptedException {
        Thread worker = activeWorker;
        if (worker != null) worker.join(2000);
    }

    public static void saveWithDialog(Runnable onSuccess) {
        if (PanicController.isActive() || EncryptedStrings.isTampered() || !DIALOG_OPEN.compareAndSet(false, true)) return;
        Thread t = new Thread(() -> {
            try {
                String path = chooseFileNative(true);
                if (!PanicController.isActive() && path != null && !path.trim().isEmpty()) {
                    File out = new File(path.trim());
                    Properties props = FeatureConfiguration.buildConfigProperties();
                    try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                        props.store(baos, null);
                        byte[] encrypted = EncryptedStrings.cipherBytes(baos.toByteArray());
                        Files.write(out.toPath(), encrypted);
                        if (!PanicController.isActive() && onSuccess != null) {
                            MinecraftClient mc = MinecraftClient.getInstance();
                            if (mc != null) mc.execute(onSuccess);
                        }
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                DIALOG_OPEN.set(false);
                activeWorker = null;
            }
        }, "Sodium-IO-Worker");
        t.setDaemon(true);
        activeWorker = t;
        t.start();
    }

    public static void loadWithDialog(Runnable onSuccess) {
        if (PanicController.isActive() || EncryptedStrings.isTampered() || !DIALOG_OPEN.compareAndSet(false, true)) return;
        Thread t = new Thread(() -> {
            try {
                String path = chooseFileNative(false);
                if (!PanicController.isActive() && path != null && !path.trim().isEmpty()) {
                    File in = new File(path.trim());
                    if (in.isFile() && in.exists()) {
                        byte[] raw = Files.readAllBytes(in.toPath());
                        byte[] decrypted = EncryptedStrings.cipherBytes(raw);
                        Properties props = new Properties();
                        props.load(new ByteArrayInputStream(decrypted));
                        if (props.isEmpty() || (props.getProperty("r") == null && props.getProperty("m0.e") == null)) {
                            props.clear();
                            props.load(new ByteArrayInputStream(raw));
                        }
                        MinecraftClient mc = MinecraftClient.getInstance();
                        if (mc != null) {
                            mc.execute(() -> {
                                if (PanicController.isActive()) return;
                                FeatureConfiguration.applyConfigProperties(props, true);
                                FeatureConfiguration.save();
                                if (onSuccess != null) onSuccess.run();
                            });
                        }
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                DIALOG_OPEN.set(false);
                activeWorker = null;
            }
        }, "Sodium-IO-Worker");
        t.setDaemon(true);
        activeWorker = t;
        t.start();
    }

    private static String chooseFileNative(boolean saveMode) {
        try {
            Class<?> tfd = Class.forName(EncryptedStrings.TFD_CLS());
            Class<?> ptrBufCls = Class.forName(EncryptedStrings.PTR_BUF());
            if (saveMode) {
                Method m = tfd.getMethod(EncryptedStrings.TFD_SAVE(), CharSequence.class, CharSequence.class,
                        ptrBufCls, CharSequence.class);
                Object res = m.invoke(null, EncryptedStrings.SAVE_CFG_BTN(), EncryptedStrings.DEF_CFG(), null, EncryptedStrings.CFG_FLT());
                return res != null ? res.toString() : null;
            } else {
                Method m = tfd.getMethod(EncryptedStrings.TFD_OPEN(), CharSequence.class, CharSequence.class,
                        ptrBufCls, CharSequence.class, boolean.class);
                Object res = m.invoke(null, EncryptedStrings.LOAD_CFG_BTN(), "", null, EncryptedStrings.CFG_FLT(), false);
                return res != null ? res.toString() : null;
            }
        } catch (Throwable ignored) {
        }

        try {
            String psCmd = saveMode ? EncryptedStrings.PS_SAVE() : EncryptedStrings.PS_OPEN();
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
