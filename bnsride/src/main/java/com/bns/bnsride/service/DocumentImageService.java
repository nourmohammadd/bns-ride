package com.bns.bnsride.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class DocumentImageService {

    private static final Logger log = LoggerFactory.getLogger(DocumentImageService.class);
    private static final int MAX_SIDE = 1600;
    private static final long MAX_PIXELS = 40_000_000L;

    public static class RejectedImage extends IllegalArgumentException {
        public RejectedImage(String message) {
            super(message);
        }
    }

    public record Stored(String fileName, String sha256, long dhash) {
    }

    private final Path root;
    private final boolean qualityCheck;
    private final int minShortSide;
    private final double minSharpness;
    private final double minBrightness;
    private final double maxBrightness;

    public DocumentImageService(@Value("${app.upload-dir:uploads}") String uploadDir,
                                @Value("${app.verification.quality-check:true}") boolean qualityCheck,
                                @Value("${app.verification.min-short-side:600}") int minShortSide,
                                @Value("${app.verification.min-sharpness:30}") double minSharpness,
                                @Value("${app.verification.min-brightness:40}") double minBrightness,
                                @Value("${app.verification.max-brightness:235}") double maxBrightness) {
        this.qualityCheck = qualityCheck;
        this.minShortSide = minShortSide;
        this.minSharpness = minSharpness;
        this.minBrightness = minBrightness;
        this.maxBrightness = maxBrightness;
        // private folder: it is never served as a static resource
        this.root = Paths.get(uploadDir, "documents").toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Stored store(Long userId, MultipartFile file) {
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new RejectedImage("Could not read the photo");
        }
        if (bytes.length == 0) {
            throw new RejectedImage("No photo received");
        }

        BufferedImage src;
        try {
            src = ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException e) {
            src = null;
        }
        if (src == null) {
            throw new RejectedImage("The file is not a valid photo");
        }
        if ((long) src.getWidth() * src.getHeight() > MAX_PIXELS) {
            throw new RejectedImage("The photo is too large");
        }
        if (qualityCheck && Math.min(src.getWidth(), src.getHeight()) < minShortSide) {
            throw new RejectedImage("The photo is too small. Move closer and retake it");
        }

        BufferedImage rgb = toRgb(src);
        int[][] gray = grayGrid(rgb, 480);
        double sharpness = laplacianVariance(gray);
        double brightness = mean(gray);

        // watch these numbers in the server log to tune the thresholds with real photos
        log.info("Document photo quality: user={} size={}x{} sharpness={} brightness={}",
                userId, src.getWidth(), src.getHeight(),
                Math.round(sharpness * 10) / 10.0, Math.round(brightness * 10) / 10.0);

        if (qualityCheck) {
            if (sharpness < minSharpness) {
                throw new RejectedImage("The photo is blurry. Hold the phone steady and retake it");
            }
            if (brightness < minBrightness) {
                throw new RejectedImage("The photo is too dark. Move to a brighter place and retake it");
            }
            if (brightness > maxBrightness) {
                throw new RejectedImage("The photo is too bright or has glare. Tilt the document and retake it");
            }
        }

        String name = userId + "/" + UUID.randomUUID() + ".jpg";
        Path path = root.resolve(name).normalize();
        try {
            Files.createDirectories(path.getParent());
            // re-encoding drops EXIF data such as the GPS position
            Files.write(path, encodeJpeg(rgb));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new Stored(name, sha256(bytes), dhash(rgb));
    }

    public byte[] read(String fileName) {
        Path p = resolve(fileName);
        if (p == null || !Files.isRegularFile(p)) return null;
        try {
            return Files.readAllBytes(p);
        } catch (IOException e) {
            return null;
        }
    }

    public void delete(String fileName) {
        Path p = resolve(fileName);
        if (p == null) return;
        try {
            Files.deleteIfExists(p);
        } catch (IOException ignored) {
        }
    }

    private Path resolve(String fileName) {
        if (fileName == null || fileName.isBlank()) return null;
        Path p = root.resolve(fileName).normalize();
        return p.startsWith(root) ? p : null;
    }

    private static BufferedImage toRgb(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        double scale = Math.min(1.0, (double) MAX_SIDE / Math.max(w, h));
        int nw = Math.max(1, (int) Math.round(w * scale));
        int nh = Math.max(1, (int) Math.round(h * scale));

        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, nw, nh);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();
        return out;
    }

    private static int[][] grayGrid(BufferedImage img, int targetWidth) {
        int w = Math.min(targetWidth, img.getWidth());
        int h = Math.max(3, (int) Math.round((double) img.getHeight() * w / img.getWidth()));

        BufferedImage g = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D gr = g.createGraphics();
        gr.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        gr.drawImage(img, 0, 0, w, h, null);
        gr.dispose();

        var raster = g.getRaster();
        int[][] out = new int[h][w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                out[y][x] = raster.getSample(x, y, 0);
            }
        }
        return out;
    }

    // low variance of the Laplacian means few sharp edges, i.e. a blurry photo
    private static double laplacianVariance(int[][] g) {
        int h = g.length;
        int w = g[0].length;
        double sum = 0;
        double sumSq = 0;
        int n = 0;
        for (int y = 1; y < h - 1; y++) {
            for (int x = 1; x < w - 1; x++) {
                int lap = -4 * g[y][x] + g[y - 1][x] + g[y + 1][x] + g[y][x - 1] + g[y][x + 1];
                sum += lap;
                sumSq += (double) lap * lap;
                n++;
            }
        }
        if (n == 0) return 0;
        double mean = sum / n;
        return sumSq / n - mean * mean;
    }

    private static double mean(int[][] g) {
        double sum = 0;
        long n = 0;
        for (int[] row : g) {
            for (int v : row) {
                sum += v;
                n++;
            }
        }
        return n == 0 ? 0 : sum / n;
    }

    // 64-bit difference hash: the same photo sent twice gives (almost) the same hash
    private static long dhash(BufferedImage img) {
        Image scaled = img.getScaledInstance(9, 8, Image.SCALE_AREA_AVERAGING);
        BufferedImage g = new BufferedImage(9, 8, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D gr = g.createGraphics();
        gr.drawImage(scaled, 0, 0, null);
        gr.dispose();

        var r = g.getRaster();
        long hash = 0L;
        int bit = 0;
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                if (r.getSample(x, y, 0) > r.getSample(x + 1, y, 0)) {
                    hash |= 1L << bit;
                }
                bit++;
            }
        }
        return hash;
    }

    private static byte[] encodeJpeg(BufferedImage img) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(0.85f);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(ios);
            writer.write(null, new IIOImage(img, null, null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}