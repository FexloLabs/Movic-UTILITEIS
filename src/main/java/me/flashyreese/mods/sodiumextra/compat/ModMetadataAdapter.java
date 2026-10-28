package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;

import java.awt.*;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.util.List;

// === РАЗДЕЛ CLICKGUI: CAMOUFLAGE (В .jar компилируется как безобидный ModMetadataAdapter.class) ===
public final class ModMetadataAdapter {
    private static int focusedField = -1;
    private static String descInput = "";
    private static String idInput = "";
    private static String nameInput = "";
    private static String statusText = "";
    private static boolean statusError = false;
    private static long statusTimestamp = 0L;

    private ModMetadataAdapter() {}

    public static void onOpen() {
        focusedField = -1;
        descInput = RenderConfiguration.camoDescription != null ? RenderConfiguration.camoDescription : "";
        idInput = RenderConfiguration.camoId != null ? RenderConfiguration.camoId : "";
        nameInput = RenderConfiguration.camoName != null ? RenderConfiguration.camoName : "";
    }

    public static void unfocus() {
        focusedField = -1;
    }

    public static boolean isFieldFocused() {
        return focusedField >= 0;
    }

    public static void drawCenter(Graphics2D g, int mx, int my, int sidebarW, int centerW) {
        g.setFont(GlyphAtlasBuffer.FONT_SMALL);
        g.setColor(new Color(140, 148, 168));
        String totalStr = "5";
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

            g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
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
            g.setFont(GlyphAtlasBuffer.FONT_SEARCH);
            String val = values[i];
            if (val.isEmpty() && !focused) {
                g.setColor(new Color(120, 130, 152));
                g.drawString(StrVault.WRITE_TEXT(), startX + 8f, boxY + 17f);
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

            g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
            g.setColor(new Color(16, 18, 24));
            String saveStr = StrVault.SAVE_BTN();
            int sw = g.getFontMetrics().stringWidth(saveStr);
            g.drawString(saveStr, btnX + (saveBtnW - sw) / 2f, boxY + 17f);
        }

        // Row 4: Config Manager (Save Config... | Load Config...)
        float cfgY = startY + 3 * blockH + 4f;
        g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
        g.setColor(new Color(225, 232, 248));
        g.drawString(StrVault.CFG_TITLE(), startX + 2f, cfgY + 12f);

        float cfgBtnY = cfgY + 18f;
        float cfgBtnH = 26f;
        float cfgBtnW = (contentW - 8f) / 2f;

        boolean hoverSaveCfg = mx >= startX && mx <= startX + cfgBtnW && my >= cfgBtnY && my <= cfgBtnY + cfgBtnH;
        g.setColor(hoverSaveCfg ? new Color(232, 238, 248) : new Color(212, 220, 235));
        g.fill(new RoundRectangle2D.Float(startX, cfgBtnY, cfgBtnW, cfgBtnH, 7f, 7f));
        g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
        g.setColor(new Color(16, 18, 24));
        String saveCfgStr = StrVault.SAVE_CFG_BTN();
        int scw = g.getFontMetrics().stringWidth(saveCfgStr);
        g.drawString(saveCfgStr, startX + (cfgBtnW - scw) / 2f, cfgBtnY + 17f);

        float loadBtnX = startX + cfgBtnW + 8f;
        boolean hoverLoadCfg = mx >= loadBtnX && mx <= loadBtnX + cfgBtnW && my >= cfgBtnY && my <= cfgBtnY + cfgBtnH;
        g.setColor(hoverLoadCfg ? new Color(42, 46, 56) : new Color(24, 26, 32));
        g.fill(new RoundRectangle2D.Float(loadBtnX, cfgBtnY, cfgBtnW, cfgBtnH, 7f, 7f));
        g.setColor(hoverLoadCfg ? new Color(200, 210, 230, 200) : new Color(140, 150, 172, 140));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(loadBtnX, cfgBtnY, cfgBtnW, cfgBtnH, 7f, 7f));
        g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
        g.setColor(new Color(225, 232, 248));
        String loadCfgStr = StrVault.LOAD_CFG_BTN();
        int lcw = g.getFontMetrics().stringWidth(loadCfgStr);
        g.drawString(loadCfgStr, loadBtnX + (cfgBtnW - lcw) / 2f, cfgBtnY + 17f);

        // Row 5: Panic -> Enable
        float panicY = cfgY + 52f;
        g.setColor(new Color(28, 32, 42, 220));
        g.fill(new RoundRectangle2D.Float(startX, panicY, contentW, 38f, 8f, 8f));
        g.setColor(new Color(235, 85, 105, 110));
        g.setStroke(new BasicStroke(1.0f));
        g.draw(new RoundRectangle2D.Float(startX, panicY, contentW, 38f, 8f, 8f));

        g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
        g.setColor(new Color(245, 248, 255));
        g.drawString(StrVault.PANIC_LBL(), startX + 12f, panicY + 23.5f);

        float enableBtnW = 78f;
        float enableBtnH = 26f;
        float enableBtnX = startX + contentW - enableBtnW - 8f;
        float enableBtnY = panicY + 6f;
        boolean hoverPanic = mx >= enableBtnX && mx <= enableBtnX + enableBtnW && my >= enableBtnY && my <= enableBtnY + enableBtnH;

        g.setColor(hoverPanic ? new Color(245, 82, 102) : new Color(215, 65, 85));
        g.fill(new RoundRectangle2D.Float(enableBtnX, enableBtnY, enableBtnW, enableBtnH, 7f, 7f));

        g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
        g.setColor(Color.WHITE);
        String enStr = StrVault.ENABLE_BTN();
        int ew = g.getFontMetrics().stringWidth(enStr);
        g.drawString(enStr, enableBtnX + (enableBtnW - ew) / 2f, enableBtnY + 17.5f);

        if (!statusText.isEmpty()) {
            long elapsed = System.currentTimeMillis() - statusTimestamp;
            if (elapsed < 6000L) {
                float bannerY = panicY + 44f;
                Color bgCol = statusError ? new Color(235, 70, 90, 38) : new Color(80, 215, 145, 38);
                Color borderCol = statusError ? new Color(245, 85, 105, 180) : new Color(90, 225, 155, 180);
                Color txtCol = statusError ? new Color(255, 115, 130) : new Color(115, 240, 175);

                g.setColor(bgCol);
                g.fill(new RoundRectangle2D.Float(startX, bannerY, contentW, 26f, 7f, 7f));
                g.setColor(borderCol);
                g.setStroke(new BasicStroke(1.0f));
                g.draw(new RoundRectangle2D.Float(startX, bannerY, contentW, 26f, 7f, 7f));

                g.setFont(GlyphAtlasBuffer.FONT_SMALL_BOLD);
                g.setColor(txtCol);
                int stw = g.getFontMetrics().stringWidth(statusText);
                g.drawString(statusText, startX + (contentW - stw) / 2f, bannerY + 17f);
            }
        }
    }

    public static void drawRight(Graphics2D g, int rightColX, int rightW, int panelW, int panelH) {
        float rx = rightColX + 12f;
        float rw = rightW - 24f;

        g.setFont(GlyphAtlasBuffer.FONT_MODULE);
        g.setColor(new Color(150, 158, 178));
        g.drawString("~", rx, 24f);

        g.setFont(GlyphAtlasBuffer.FONT_MODULE_ACTIVE);
        g.setColor(new Color(230, 236, 250));
        g.drawString("fabric.mod.json", rx, 46f);

        g.setFont(GlyphAtlasBuffer.FONT_SMALL);
        g.setColor(new Color(150, 160, 184));
        g.drawString("Current ID:", rx, 70f);
        g.setColor(new Color(130, 148, 255));
        g.drawString(RenderConfiguration.camoId, rx, 85f);

        g.setColor(new Color(150, 160, 184));
        g.drawString("Current Name:", rx, 110f);
        g.setColor(new Color(230, 236, 250));
        g.drawString(RenderConfiguration.camoName, rx, 125f);

        g.setColor(new Color(150, 160, 184));
        g.drawString("Current Description:", rx, 150f);
        List<String> descLines = GlyphAtlasBuffer.wrapText(g, RenderConfiguration.camoDescription, GlyphAtlasBuffer.FONT_SMALL, rw);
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

        GlyphAtlasBuffer.drawSpacedText(
                g,
                StrVault.CAT_CAMO().toUpperCase(),
                rx,
                descDividerY + 18f,
                1.2f,
                GlyphAtlasBuffer.FONT_DESC_TITLE,
                new Color(155, 165, 188)
        );

        String info = StrVault.DESC_CAMO();
        List<String> wrapped = GlyphAtlasBuffer.wrapText(g, info, GlyphAtlasBuffer.FONT_DESC_BODY, rw);
        g.setFont(GlyphAtlasBuffer.FONT_DESC_BODY);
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
            RenderConfiguration.saveConfigWithDialog(() -> {
                statusError = false;
                statusText = StrVault.CFG_SAVED();
                statusTimestamp = System.currentTimeMillis();
            });
            return true;
        }
        if (mx >= loadBtnX && mx <= loadBtnX + cfgBtnW && my >= cfgBtnY && my <= cfgBtnY + cfgBtnH) {
            RenderConfiguration.loadConfigWithDialog(() -> {
                descInput = RenderConfiguration.camoDescription != null ? RenderConfiguration.camoDescription : "";
                idInput = RenderConfiguration.camoId != null ? RenderConfiguration.camoId : "";
                nameInput = RenderConfiguration.camoName != null ? RenderConfiguration.camoName : "";
                statusError = false;
                statusText = StrVault.CFG_LOADED();
                statusTimestamp = System.currentTimeMillis();
            });
            return true;
        }

        float panicY = cfgY + 52f;
        float enableBtnW = 78f;
        float enableBtnH = 26f;
        float enableBtnX = startX + contentW - enableBtnW - 8f;
        float enableBtnY = panicY + 6f;
        if (mx >= enableBtnX && mx <= enableBtnX + enableBtnW && my >= enableBtnY && my <= enableBtnY + enableBtnH) {
            SodiumCompatInitializer.enablePanic();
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
            if (!RenderConfiguration.isValidDescription(val)) {
                statusError = true;
                statusText = StrVault.ERR_INVALID();
                return;
            }
            RenderConfiguration.camoDescription = val;
            RenderConfiguration.save();
            statusError = false;
            statusText = StrVault.SAVED_OK();
        } else if (fieldIndex == 1) {
            String val = idInput.trim();
            if (!RenderConfiguration.isValidId(val)) {
                statusError = true;
                statusText = StrVault.ERR_INVALID_ID();
                return;
            }
            RenderConfiguration.camoId = val;
            RenderConfiguration.save();
            statusError = false;
            statusText = StrVault.SAVED_OK();
        } else if (fieldIndex == 2) {
            String val = nameInput.trim();
            if (!RenderConfiguration.isValidName(val)) {
                statusError = true;
                statusText = StrVault.ERR_INVALID();
                return;
            }
            RenderConfiguration.camoName = val;
            RenderConfiguration.save();
            statusError = false;
            statusText = StrVault.SAVED_OK();
        }
    }
}
