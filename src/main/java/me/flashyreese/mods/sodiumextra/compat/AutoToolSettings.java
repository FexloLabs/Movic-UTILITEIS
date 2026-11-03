package me.flashyreese.mods.sodiumextra.compat;
import java.awt.*;
import java.awt.geom.*;
final class AutoToolSettings {
    private AutoToolSettings() {}
    static void draw(Graphics2D g,float x,float width,float y) {
        g.setFont(OverlayTextureRenderer.FONT_SMALL_BOLD); g.setColor(new Color(206,218,233));
        g.drawString("Открывать инвентарь на 200 мс",x,y);
        g.setColor(AutoToolFeature.showInventory?OverlayTextureRenderer.GLASS_ACCENT:new Color(51,64,81));
        g.fill(new RoundRectangle2D.Float(x+width-29,y-11,29,14,12,12)); g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(x+width-(AutoToolFeature.showInventory?13:26),y-9,10,10));
    }
    static boolean click(double mx,double my,int button,float x,float width,float y) {
        if(button!=0||mx<x||mx>x+width||my<y-13||my>y+10)return false;
        AutoToolFeature.showInventory=!AutoToolFeature.showInventory; FeatureConfiguration.save(); return true;
    }
}
