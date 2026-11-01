package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;

import java.awt.*;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.util.List;

// === РАЗДЕЛ CLICKGUI: CAMOUFLAGE (В .jar компилируется как безобидный ModMetadataEditor.class) ===
public final class ModMetadataEditor {
    private static int focusedField = -1;
    private static String descInput = "";
    private static String idInput = "";
    private static String nameInput = "";
    private static String statusText = "";
    private static boolean statusError = false;
    private static long statusTimestamp = 0L;

    private ModMetadataEditor() {}

    public static void onOpen() {
        focusedField = -1;
        descInput = FeatureConfiguration.camoDescription != null ? FeatureConfiguration.camoDescription : "";
        idInput = FeatureConfiguration.camoId != null ? FeatureConfiguration.camoId : "";
        nameInput = FeatureConfiguration.camoName != null ? FeatureConfiguration.camoName : "";
    }

    public static void unfocus() {
        focusedField = -1;
    }

    public static boolean isFieldFocused() {
        return focusedField >= 0;
    }

    public static void drawCenter(Graphics2D g, int mx, int my, int sidebarW, int centerW) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL);
        g.setColor(new Color(140, 148, 168));
        String totalStr = "6";
        int tw = g.getFontMetrics().stringWidth(totalStr);
        g.drawString(totalStr, sidebarW + centerW - 22f - tw, 27.5f);

        String[] labels = new String[]{"Description", "ID", "Name"};
        String[] values = new String[]{descInput, idInput, nameInput};

        float startX = sidebarW + 12f;
        float contentW = centerW - 28f;
        float startY = 46f;
        float blockH = 49f;

        for (int i = 0; i < 3; i++) {
            float ry = startY + i * blockH;

            g.setFont(OverlayTextureRenderer.FONT_MODULE_ACTIVE);
            g.setColor(new Color(225, 232, 248));
            g.drawString(labels[i], startX + 2f, ry + 12f);

            float boxY = ry + 17f;
            float saveBtnW = 54f;
            float boxW = contentW - saveBtnW - 6f;
            float boxH = 25f;
            boolean focused = (focusedField == i);
            boolean hoverBox = mx >= startX && mx <= startX + boxW && my >= boxY && my <= boxY + boxH;

            g.setColor(focused ? new Color(20, 23, 30) : new Color(26, 30, 39));
            g.fill(new RoundRectangle2D.Float(startX, boxY, boxW, boxH, 7f, 7f));

            g.setColor(focused ? new Color(215, 222, 238, 220) : (hoverBox ? new Color(130, 140, 165, 180) : new Color(60, 66, 80, 140)));
            g.setStroke(new BasicStroke(focused ? 1.3f : 1.0f));
            g.draw(new RoundRectangle2D.Float(startX, boxY, boxW, boxH, 7f, 7f));

            Shape prevClip = g.getClip();
            g.clipRect((int) (startX + 6), (int) boxY, (int) (boxW - 12), (int) boxH);
            g.setFont(OverlayTextureRenderer.FONT_SEARCH);
            String val = values[i];
            if (val.isEmpty() && !focused) {
                g.setColor(new Color(120, 130, 152));
                g.drawString(EncryptedStrings.WRITE_TEXT(), startX + 8f, boxY + 17f);
            } else {
                g.setColor(new Color(240, 244, 255));
                String cursor = (focused && (System.currentTimeMillis() / 500) % 2 == 0) ? "|" : "";
                String display = val + cursor;
                int dWidth = g.getFontMetrics().stringWidth(display);
                float textX = startX + 8f;
                if (dWidth > boxW - 16f) {
                    textX = startX + boxW - 8f - dWidth;
                }
                g.drawString(display, textX, boxY + 17f);
            }
            g.setClip(prevClip);

            float btnX = startX + boxW + 6f;
            boolean hoverSave = mx >= btnX && mx <= btnX + saveBtnW && my >= boxY && my <= boxY + boxH;
            g.setColor(hoverSave ? new Color(232, 238, 248) : new Color(212, 220, 235));
            g.fill(new RoundRectangle2D.Float(btnX, boxY, saveBtnW, boxH, 7f, 7f));

            g.setFont(OverlayTextureRenderer.FONT_MODULE_ACTIVE);
            g.setColor(new Color(16, 18, 24));
            String saveStr = EncryptedStrings.SAVE_BTN();
            int sw = g.getFontMetrics().stringWidth(saveStr);
            g.drawString(saveStr, btnX + (saveBtnW - sw) / 2f, boxY + 17f);
        }

        // Row 4: Config Manager (Save Config... | Load Config...)
        float cfgY = startY + 3 * blockH + 4f;
        g.setFont(OverlayTextureRenderer.FONT_MODULE_ACTIVE);
        g.setColor(new Color(225, 232, 248));
        g.drawString(EncryptedStrings.CFG_TITLE(), startX + 2f, cfgY + 12f);

        float cfgBtnY = cfgY + 18f;
        float cfgBtnH = 26f;
        float cfgBtnW = (contentW - 8f) / 2f;

        boolean hoverSaveCfg = mx >= startX && mx <= startX + cfgBtnW && my >= cfgBtnY && my <= cfgBtnY + cfgBtnH;
        g.setColor(hoverSaveCfg ? new Color(232, 238, 248) : new Color(212, 220, 235));
        g.fill(new RoundRectangle2D.Float(startX, cfgBtnY, cfgBtnW, cfgBtnH, 7f, 7f));
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(16, 18, 24));
        String saveCfgStr = EncryptedStrings.SAVE_CFG_BTN();
        int scw = g.getFontMetrics().stringWidth(saveCfgStr);
        g.drawString(saveCfgStr, startX + (cfgBtnW - scw) / 2f, cfgBtnY + 17f);

        float loadBtnX = startX + cfgBtnW + 8f;
        boolean hoverLoadCfg = mx >= loadBtnX && mx <= loadBtnX + cfgBtnW && my >= cfgBtnY && my <= cfgBtnY + cfgBtnH;
        g.setColor(hoverLoadCfg ? new Color(42, 46, 56) : new Color(24, 26, 32));
        g.fill(new RoundRectangle2D.Float(loadBtnX, cfgBtnY, cfgBtnW, cfgBtnH, 7f, 7f));
        g.setColor(hoverLoadCfg ? new Color(200, 210, 230, 200) : new Color(140, 150, 172, 140));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(loadBtnX, cfgBtnY, cfgBtnW, cfgBtnH, 7f, 7f));
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
        g.setColor(new Color(225, 232, 248));
        String loadCfgStr = EncryptedStrings.LOAD_CFG_BTN();
        int lcw = g.getFontMetrics().stringWidth(loadCfgStr);
        g.drawString(loadCfgStr, loadBtnX + (cfgBtnW - lcw) / 2f, cfgBtnY + 17f);

        if (!statusText.isEmpty()) {
            long elapsed = System.currentTimeMillis() - statusTimestamp;
            if (elapsed < 6000L) {
                float bannerY = cfgY + 52f;
                Color bgCol = statusError ? new Color(235, 70, 90, 38) : new Color(80, 215, 145, 38);
                Color borderCol = statusError ? new Color(245, 85, 105, 180) : new Color(90, 225, 155, 180);
                Color txtCol = statusError ? new Color(255, 115, 130) : new Color(115, 240, 175);

                g.setColor(bgCol);
                g.fill(new RoundRectangle2D.Float(startX, bannerY, contentW, 26f, 7f, 7f));
                g.setColor(borderCol);
                g.setStroke(new BasicStroke(1.0f));
                g.draw(new RoundRectangle2D.Float(startX, bannerY, contentW, 26f, 7f, 7f));

                g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);
                g.setColor(txtCol);
                int stw = g.getFontMetrics().stringWidth(statusText);
                g.drawString(statusText, startX + (contentW - stw) / 2f, bannerY + 17f);
            }
        }

        float panicY = 314f;
        boolean hoverPanic = mx >= startX && mx <= startX + contentW && my >= panicY && my < panicY + 40f;
        g.setColor(hoverPanic ? new Color(103, 38, 49) : new Color(67, 32, 41));
        g.fill(new RoundRectangle2D.Float(startX, panicY, contentW, 40f, 8f, 8f));
        g.setColor(hoverPanic ? new Color(240, 112, 128) : new Color(163, 78, 92));
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Float(startX + 0.5f, panicY + 0.5f, contentW - 1f, 39f, 8f, 8f));
        g.setFont(OverlayTextureRenderer.FONT_MODULE_ACTIVE);
        g.setColor(new Color(255, 239, 242));
        g.drawString("PANIC", startX + 12f, panicY + 17f);
        g.setFont(OverlayTextureRenderer.FONT_SMALL);
        g.setColor(new Color(225, 180, 188));
        g.drawString("Скрыть Movic до перезапуска игры", startX + 12f, panicY + 32f);
    }

    public static void drawRight(Graphics2D g, int rightColX, int rightW, int panelW, int panelH) {
        float rx = rightColX + 12f;
        float rw = rightW - 24f;

        g.setFont(OverlayTextureRenderer.FONT_MODULE);
        g.setColor(new Color(150, 158, 178));
        g.drawString("~", rx, 24f);

        g.setFont(OverlayTextureRenderer.FONT_MODULE_ACTIVE);
        g.setColor(new Color(230, 236, 250));
        g.drawString("fabric.mod.json", rx, 46f);

        g.setFont(OverlayTextureRenderer.FONT_SMALL);
        g.setColor(new Color(150, 160, 184));
        g.drawString("Current ID:", rx, 70f);
        g.setColor(new Color(130, 148, 255));
        g.drawString(FeatureConfiguration.camoId, rx, 85f);

        g.setColor(new Color(150, 160, 184));
        g.drawString("Current Name:", rx, 110f);
        g.setColor(new Color(230, 236, 250));
        g.drawString(FeatureConfiguration.camoName, rx, 125f);

        g.setColor(new Color(150, 160, 184));
        g.drawString("Current Description:", rx, 150f);
        List<String> descLines = OverlayTextureRenderer.wrapText(g, FeatureConfiguration.camoDescription, OverlayTextureRenderer.FONT_SMALL, rw);
        g.setColor(new Color(200, 208, 226));
        float dy = 165f;
        for (int i = 0; i < Math.min(4, descLines.size()); i++) {
            g.drawString(descLines.get(i), rx, dy);
            dy += 14f;
        }

        float descDividerY = panelH - 86f;
        g.setColor(new Color(75, 82, 100, 110));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new Line2D.Float(rightColX + 10f, descDividerY, panelW - 10f, descDividerY));

        OverlayTextureRenderer.drawSpacedText(
                g,
                EncryptedStrings.CAT_CAMO().toUpperCase(),
                rx,
                descDividerY + 18f,
                1.2f,
                OverlayTextureRenderer.FONT_DESC_TITLE,
                new Color(155, 165, 188)
        );

        String info = EncryptedStrings.DESC_CAMO();
        List<String> wrapped = OverlayTextureRenderer.wrapText(g, info, OverlayTextureRenderer.FONT_DESC_BODY, rw);
        g.setFont(OverlayTextureRenderer.FONT_DESC_BODY);
        g.setColor(new Color(195, 204, 222));
        float lineY = descDividerY + 35f;
        for (String line : wrapped) {
            g.drawString(line, rx, lineY);
            lineY += 14.5f;
        }
    }

    public static boolean mouseClicked(double mx, double my, int button, int sidebarW, int centerW) {
        float startX = sidebarW + 12f;
        float contentW = centerW - 28f;
        float startY = 46f;
        float blockH = 49f;
        float saveBtnW = 54f;
        float boxW = contentW - saveBtnW - 6f;
        float boxH = 25f;

        if (button == 0 && mx >= startX && mx <= startX + contentW && my >= 314f && my < 354f) {
            PanicController.activate(MinecraftClient.getInstance());
            return true;
        }

        focusedField = -1;
        for (int i = 0; i < 3; i++) {
            float ry = startY + i * blockH;
            float boxY = ry + 17f;
            if (mx >= startX && mx <= startX + boxW && my >= boxY && my <= boxY + boxH) {
                focusedField = i;
                if (button == 1) {
                    if (i == 0) descInput = "";
                    else if (i == 1) idInput = "";
                    else nameInput = "";
                }
                return true;
            }
            float btnX = startX + boxW + 6f;
            if (mx >= btnX && mx <= btnX + saveBtnW && my >= boxY && my <= boxY + boxH) {
                handleFieldSave(i);
                return true;
            }
        }

        float cfgY = startY + 3 * blockH + 4f;
        float cfgBtnY = cfgY + 18f;
        float cfgBtnH = 26f;
        float cfgBtnW = (contentW - 8f) / 2f;
        float loadBtnX = startX + cfgBtnW + 8f;

        if (mx >= startX && mx <= startX + cfgBtnW && my >= cfgBtnY && my <= cfgBtnY + cfgBtnH) {
            FeatureConfiguration.saveConfigWithDialog(() -> {
                statusError = false;
                statusText = EncryptedStrings.CFG_SAVED();
                statusTimestamp = System.currentTimeMillis();
            });
            return true;
        }
        if (mx >= loadBtnX && mx <= loadBtnX + cfgBtnW && my >= cfgBtnY && my <= cfgBtnY + cfgBtnH) {
            FeatureConfiguration.loadConfigWithDialog(() -> {
                descInput = FeatureConfiguration.camoDescription != null ? FeatureConfiguration.camoDescription : "";
                idInput = FeatureConfiguration.camoId != null ? FeatureConfiguration.camoId : "";
                nameInput = FeatureConfiguration.camoName != null ? FeatureConfiguration.camoName : "";
                statusError = false;
                statusText = EncryptedStrings.CFG_LOADED();
                statusTimestamp = System.currentTimeMillis();
            });
            return true;
        }

        return true;
    }

    public static boolean keyPressed(int key, int mods) {
        if (focusedField < 0) return false;
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            focusedField = -1;
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER) {
            handleFieldSave(focusedField);
            focusedField = -1;
            return true;
        }
        if (key == GLFW.GLFW_KEY_BACKSPACE) {
            if (focusedField == 0 && !descInput.isEmpty()) {
                descInput = descInput.substring(0, descInput.length() - 1);
            } else if (focusedField == 1 && !idInput.isEmpty()) {
                idInput = idInput.substring(0, idInput.length() - 1);
            } else if (focusedField == 2 && !nameInput.isEmpty()) {
                nameInput = nameInput.substring(0, nameInput.length() - 1);
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_V && (mods & GLFW.GLFW_MOD_CONTROL) != 0) {
            String clip = MinecraftClient.getInstance().keyboard.getClipboard();
            if (clip != null && !clip.isEmpty()) {
                clip = clip.replace("\r", "").replace("\n", " ");
                appendText(clip);
            }
            return true;
        }
        return true;
    }

    public static boolean charTyped(String str) {
        if (focusedField < 0) return false;
        appendText(str);
        return true;
    }

    private static void appendText(String str) {
        if (focusedField == 0 && descInput.length() + str.length() <= 180) {
            descInput += str;
        } else if (focusedField == 1 && idInput.length() + str.length() <= 64) {
            idInput += str;
        } else if (focusedField == 2 && nameInput.length() + str.length() <= 64) {
            nameInput += str;
        }
    }

    private static void handleFieldSave(int fieldIndex) {
        statusTimestamp = System.currentTimeMillis();
        if (fieldIndex == 0) {
            String val = descInput.trim();
            if (!FeatureConfiguration.isValidDescription(val)) {
                statusError = true;
                statusText = EncryptedStrings.ERR_INVALID();
                return;
            }
            FeatureConfiguration.camoDescription = val;
            FeatureConfiguration.saveMetadata();
            statusError = false;
            statusText = EncryptedStrings.SAVED_OK();
        } else if (fieldIndex == 1) {
            String val = idInput.trim();
            if (!FeatureConfiguration.isValidId(val)) {
                statusError = true;
                statusText = EncryptedStrings.ERR_INVALID_ID();
                return;
            }
            FeatureConfiguration.camoId = val;
            FeatureConfiguration.saveMetadata();
            statusError = false;
            statusText = EncryptedStrings.SAVED_OK();
        } else if (fieldIndex == 2) {
            String val = nameInput.trim();
            if (!FeatureConfiguration.isValidName(val)) {
                statusError = true;
                statusText = EncryptedStrings.ERR_INVALID();
                return;
            }
            FeatureConfiguration.camoName = val;
            FeatureConfiguration.saveMetadata();
            statusError = false;
            statusText = EncryptedStrings.SAVED_OK();
        }
    }
}
