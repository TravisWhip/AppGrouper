package appgrouper.ui;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.swing.Icon;
import javax.swing.filechooser.FileSystemView;

public final class Icons {
    private static final Map<String, Icon> CACHE = new HashMap<>();

    private Icons() {}

    /** The 16-pixel icon of an executable, or null. */
    static Icon of(String exePath) {
        if (exePath == null || exePath.isEmpty()) return null;
        return CACHE.computeIfAbsent(exePath, p -> {
            File f = new File(p);
            return f.exists() ? FileSystemView.getFileSystemView().getSystemIcon(f) : null;
        });
    }

    static List<Image> app() { return List.of(draw(16), draw(32), draw(48), draw(256)); }

    public static BufferedImage draw(int s) {
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.scale(s / 16.0, s / 16.0);
        g.setColor(Theme.ACCENT);
        g.fillRoundRect(0, 1, 16, 14, 4, 4);
        g.setColor(Color.WHITE);
        g.fillRect(2, 5, 5, 8);
        g.setColor(new Color(0xCFE0FF));
        g.fillRect(8, 5, 6, 4);
        g.fillRect(8, 10, 6, 3);
        g.dispose();
        return img;
    }
}
