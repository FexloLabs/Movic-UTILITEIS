package me.flashyreese.mods.sodiumextra.compat;

import java.awt.*;
import java.awt.geom.*;
import java.util.Locale;
import java.util.Properties;

final class NameTagsSettings {
    static volatile float scale=1f;
    private static boolean dragging;
    private NameTagsSettings() {}
    static void write(Properties properties) { properties.setProperty("nametags.scale",String.format(Locale.ROOT,"%.3f",scale)); }
    static void read(Properties properties) {
        try { float value=Float.parseFloat(properties.getProperty("nametags.scale","1"));scale=Float.isFinite(value)?Math.max(.5f,Math.min(2f,value)):1f; }
        catch(NumberFormatException invalid){scale=1f;}
    }
    static void draw(Graphics2D g,float x,float width,float y) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD);g.setColor(new Color(206,218,233));
        g.drawString("Размер",x,y);String value=Math.round(scale*100)+"%";
        g.drawString(value,x+width-g.getFontMetrics().stringWidth(value),y);
        float fraction=(scale-.5f)/1.5f;
        g.setColor(new Color(47,59,73));g.fill(new RoundRectangle2D.Float(x,y+8,width,6,6,6));
        g.setColor(OverlayTextureRenderer.GLASS_ACCENT);g.fill(new RoundRectangle2D.Float(x,y+8,width*fraction,6,6,6));
        float diameter=dragging?12:10;g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(x+width*fraction-diameter/2,y+11-diameter/2,diameter,diameter));
    }
    static boolean click(double mx,double my,int button,float x,float width,float y) {
        if(button!=0||mx<x-6||mx>x+width+6||my<y+3||my>y+21)return false;
        dragging=true;update(mx,x,width);return true;
    }
    static boolean drag(double mx,float x,float width) { if(!dragging)return false;update(mx,x,width);return true; }
    static boolean release() { if(!dragging)return false;dragging=false;FeatureConfiguration.save();return true; }
    static void cancelDrag(){dragging=false;}
    private static void update(double mx,float x,float width) { scale=Math.round((.5+1.5*Math.max(0,Math.min(1,(mx-x)/Math.max(1,width))))*100)/100f; }
}
