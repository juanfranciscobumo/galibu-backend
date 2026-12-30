package com.galibu.backend.monitor;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.EnumMap;
import java.util.Map;
import javax.imageio.ImageIO;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * QR de descarga del APK de Bues App dentro del monitor. El QR codifica el
 * enlace público de la última release de GitHub: puede escanearse desde un
 * dispositivo Android o descargarse como PNG ({@code ?download=true}).
 */
@RestController
@RequestMapping("/monitor")
public class AppQrController {

    /** Enlace "latest": GitHub lo redirige al APK de la última release publicada. */
    public static final String APK_URL =
        "https://github.com/juanfranciscobumo/galibu-frontend/releases/latest/download/BuesApp-release.apk";
    public static final String QR_DOWNLOAD_FILENAME = "BuesApp-descarga-qr.png";
    private static final int QR_SIZE = 512;

    private final byte[] qrPng;

    public AppQrController() {
        this.qrPng = generateQrPng(APK_URL);
    }

    @GetMapping(value = "/app-qr.png", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> qr(
        @RequestParam(name = "download", defaultValue = "false") boolean download
    ) {
        ResponseEntity.BodyBuilder response = ResponseEntity.ok()
            .contentType(MediaType.IMAGE_PNG)
            .cacheControl(CacheControl.noStore());
        if (download) {
            response.header(
                HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(QR_DOWNLOAD_FILENAME).build().toString());
        }
        return response.body(qrPng);
    }

    static byte[] generateQrPng(String text) {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        hints.put(EncodeHintType.MARGIN, 2);
        try {
            BitMatrix matrix = new QRCodeWriter()
                .encode(text, BarcodeFormat.QR_CODE, QR_SIZE, QR_SIZE, hints);
            BufferedImage image = new BufferedImage(
                matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int x = 0; x < matrix.getWidth(); x++) {
                    image.setRGB(x, y, matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (WriterException e) {
            throw new IllegalStateException("No se pudo generar el QR de descarga", e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
