package me.flashyreese.mods.sodiumextra.compat;

import java.awt.*;
import java.awt.geom.*;

final class StorageEspSettings {
    static final float HEIGHT = 286;
    private static int dragging = -1;
    private static final float[] SLIDERS = {0, 178, 214, 250};
    private StorageEspSettings() {}

    static void draw(Graphics2D g, float x, float width, float y) {
        slider(g, x, width, y, "Дистанция", StorageEspOptions.distance + " м", (StorageEspOptions.distance-4)/252f, false);
        String[] labels = {"Сундуки", "Шалкеры", "Бочки", "Сквозь стены", "Полупрозрачная заливка"};
        boolean[] values = {StorageEspOptions.chests, StorageEspOptions.shulkers, StorageEspOptions.barrels, StorageEspOptions.throughWalls, StorageEspOptions.fill};
        for (int i = 0; i < labels.length; i++) {
            float row = y + 36 + i * 26;
            g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD); g.setColor(new Color(206,218,233)); g.drawString(labels[i], x, row);
            g.setColor(values[i] ? OverlayTextureRenderer.GLASS_ACCENT : new Color(51,64,81));
            g.fill(new RoundRectangle2D.Float(x+width-29, row-11, 29, 14, 12,12));
            g.setColor(Color.WHITE); g.fill(new Ellipse2D.Float(x+width-(values[i]?13:26),row-9,10,10));
        }
        int[] colors = {StorageEspOptions.chestColor, StorageEspOptions.shulkerColor, StorageEspOptions.barrelColor};
        String[] names = {"Цвет сундуков", "Цвет шалкеров", "Цвет бочек"};
        for (int i=0;i<3;i++) {
            float hue=Color.RGBtoHSB(colors[i]>>16&255, colors[i]>>8&255, colors[i]&255,null)[0];
            slider(g,x,width,y+SLIDERS[i+1],names[i],String.format("#%06X",colors[i]),hue,true);
        }
    }

    private static void slider(Graphics2D g,float x,float width,float y,String label,String value,float fraction,boolean hue) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD); g.setColor(new Color(206,218,233)); g.drawString(label,x,y); g.drawString(value,x+width-g.getFontMetrics().stringWidth(value),y);
        if(hue) g.setPaint(new LinearGradientPaint(x,y+8,x+width,y+8,new float[]{0,.1667f,.3333f,.5f,.6667f,.8333f,1},new Color[]{Color.RED,Color.YELLOW,Color.GREEN,Color.CYAN,Color.BLUE,Color.MAGENTA,Color.RED}));
        else g.setColor(new Color(54,84,109));
        g.fill(new RoundRectangle2D.Float(x,y+8,width,6,6,6)); g.setColor(Color.WHITE); g.fill(new Ellipse2D.Float(x+width*fraction-5,y+6,10,10));
    }

    static boolean click(double mx,double my,int button,float x,float width,float y) {
        if(button!=0 || mx<x-6 || mx>x+width+6) return false;
        for(int i=0;i<5;i++) if(my>=y+36+i*26-13 && my<=y+36+i*26+6) {
            switch(i) {case 0 -> StorageEspOptions.chests=!StorageEspOptions.chests; case 1 -> StorageEspOptions.shulkers=!StorageEspOptions.shulkers; case 2 -> StorageEspOptions.barrels=!StorageEspOptions.barrels; case 3 -> StorageEspOptions.throughWalls=!StorageEspOptions.throughWalls; case 4 -> StorageEspOptions.fill=!StorageEspOptions.fill;}
            FeatureConfiguration.save(); return true;
        }
        for(int i=0;i<SLIDERS.length;i++) if(my>=y+SLIDERS[i]+3 && my<=y+SLIDERS[i]+21) { dragging=i; update(mx,x,width); return true; }
        return false;
    }
    static boolean drag(double mx,float x,float width) { if(dragging<0)return false; update(mx,x,width); return true; }
    static boolean release() { if(dragging<0)return false; dragging=-1; FeatureConfiguration.save(); return true; }
    private static void update(double mx,float x,float width) {
        float fraction=(float)Math.max(0,Math.min(1,(mx-x)/Math.max(1,width)));
        if(dragging==0) StorageEspOptions.distance=Math.round(4+252*fraction);
        else {int color=Color.HSBtoRGB(fraction,.72f,1)&0xFFFFFF; if(dragging==1) StorageEspOptions.chestColor=color; else if(dragging==2) StorageEspOptions.shulkerColor=color; else StorageEspOptions.barrelColor=color;}
    }
}
