package appgrouper;

import appgrouper.ui.Icons;

import java.io.*;
import java.nio.*;
import java.nio.file.*;

import javax.imageio.ImageIO;

/** Writes the app icon as an .ico file, for packaging. */
public class IconFile {
    public static void main(String[] a) throws IOException {
        int[] sizes = {16, 32, 48, 256};
        ByteArrayOutputStream images = new ByteArrayOutputStream();
        ByteBuffer head = ByteBuffer.allocate(6 + 16 * sizes.length).order(ByteOrder.LITTLE_ENDIAN);
        head.putShort((short) 0).putShort((short) 1).putShort((short) sizes.length);
        for (int s : sizes) {
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(Icons.draw(s), "png", png);
            head.put((byte) s).put((byte) s).putShort((short) 0).putShort((short) 1).putShort((short) 32)
                    .putInt(png.size()).putInt(head.capacity() + images.size());
            png.writeTo(images);
        }
        try (OutputStream out = Files.newOutputStream(Path.of(a[0]))) {
            out.write(head.array());
            images.writeTo(out);
        }
    }
}
