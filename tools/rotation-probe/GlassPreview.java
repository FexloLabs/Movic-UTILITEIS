package me.flashyreese.mods.sodiumextra.compat;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

public class GlassPreview {
    public static void main(String[] args) throws Exception {
        var image = new BufferedImage(1000, 650, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(32, 75, 83), 1000, 650, new Color(19, 24, 48)));
        g.fillRect(0, 0, 1000, 650);
        g.setColor(new Color(85, 116, 108));
        g.fillOval(500, 80, 600, 600);
        LiquidGlass.draw(g, 75, 110, 850, 440, 32, 1, 1);
        g.setColor(new Color(93,150,182,25));
        g.fillRoundRect(75,110,185,440,32,32);
        g.setFont(new Font("SansSerif", Font.BOLD, 23));
        g.setColor(Color.WHITE); g.drawString("Movic", 102,153);
        String[] cats={"Combat", "Movement", "Visual", "Player", "TEST"};
        for(int i=0;i<cats.length;i++) {
            if(i==2) LiquidGlass.draw(g, 88, 180+i*52, 158, 40, 22, 1,0);
            g.setColor(i==2?Color.WHITE:new Color(185,207,219));
            g.setFont(new Font("SansSerif",Font.PLAIN,16));g.drawString(cats[i],104,205+i*52);
        }
        LiquidGlass.draw(g,285,132,610,42,24,.6f,0);
        g.setColor(new Color(190,213,228));g.drawString("Search modules...",305,159);
        String[] modules={"ESP", "China Hat", "JumpCircles", "Trails", "ItemPhysics", "NoOverlay"};
        for(int i=0;i<modules.length;i++) {
            int y=193+i*53;
            LiquidGlass.draw(g,285,y,610,43,20,i%2,0);
            g.setColor(Color.WHITE);g.drawString(modules[i],307,y+27);
            g.setColor(i%2==0?new Color(137,225,244):new Color(77,99,115));g.fillRoundRect(833,y+12,42,20,20,20);
            g.setColor(Color.WHITE);g.fillOval(i%2==0?856:836,y+15,14,14);
        }
        LiquidGlass.draw(g,75,35,350,38,38,.8f,0);
        g.setColor(Color.WHITE);g.drawString("Movic    144 FPS    28 ms    12:34",92,60);
        LiquidGlass.draw(g,655,575,270,56,24,.8f,0);
        g.setColor(Color.WHITE);g.drawString("Target   18.0 HP",675,599);
        g.setColor(new Color(137,225,244));g.fillRoundRect(675,612,200,5,5,5);
        g.dispose();ImageIO.write(image,"png",new File("build/liquid-glass-preview.png"));
    }
}
