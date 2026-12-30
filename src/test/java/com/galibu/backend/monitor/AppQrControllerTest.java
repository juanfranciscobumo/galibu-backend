package com.galibu.backend.monitor;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

class AppQrControllerTest {

    private final AppQrController controller = new AppQrController();

    @Test
    void qrEncodesLatestApkDownloadUrl() throws Exception {
        ResponseEntity<byte[]> response = controller.qr(false);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_PNG);
        assertThat(response.getHeaders().getCacheControl()).contains("no-store");
        assertThat(response.getHeaders().getFirst("Content-Disposition")).isNull();

        byte[] png = response.getBody();
        assertThat(png).isNotEmpty();
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(image.getWidth()).isEqualTo(512);
        assertThat(image.getHeight()).isEqualTo(512);
        int[] pixels = image.getRGB(
            0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
        Result decoded = new MultiFormatReader().decode(new BinaryBitmap(
            new HybridBinarizer(new RGBLuminanceSource(image.getWidth(), image.getHeight(), pixels))));
        assertThat(decoded.getText()).isEqualTo(AppQrController.APK_URL);
    }

    @Test
    void downloadParameterServesPngAsAttachment() {
        ResponseEntity<byte[]> response = controller.qr(true);

        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_PNG);
        ContentDisposition disposition = response.getHeaders().getContentDisposition();
        assertThat(disposition).isNotNull();
        assertThat(disposition.isAttachment()).isTrue();
        assertThat(disposition.getFilename()).isEqualTo(AppQrController.QR_DOWNLOAD_FILENAME);
        assertThat(response.getBody()).isNotEmpty();
    }
}
