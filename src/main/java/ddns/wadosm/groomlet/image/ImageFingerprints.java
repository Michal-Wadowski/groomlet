package ddns.wadosm.groomlet.image;

import ddns.wadosm.groomlet.GroomletProperties;
import jakarta.inject.Singleton;
import lombok.extern.slf4j.Slf4j;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Downloads the first photos of an offer (small versions where the CDN offers them) and fingerprints them. Photos
 * are fetched from the portals' image CDNs, not their pages, one after another.
 */
@Slf4j
@Singleton
public class ImageFingerprints {

    private static final int OK = 200;
    /** Size tokens in CDN URLs that can be swapped for a small version without breaking a signature. */
    private static final Map<Pattern, String> SMALL_VERSIONS = Map.of(
            Pattern.compile(";s=\\d+x\\d+"), ";s=314x236",
            Pattern.compile("image;s=\\d+x\\d+$"), "image;s=400x300",
            Pattern.compile("/3x2_l:fill_and_crop/"), "/3x2_m:fill_and_crop/",
            Pattern.compile("/pictures/big/"), "/pictures/small/",
            Pattern.compile("/adpics/original/"), "/adpics/middle/",
            Pattern.compile("/1000x901c/"), "/350x250c/");

    private final HttpClient client;
    private final GroomletProperties properties;

    public ImageFingerprints(GroomletProperties properties) {
        this.properties = properties;
        this.client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(properties.crawl().requestTimeout())
                .build();
    }

    public List<Long> of(List<String> imageUrls) {
        List<Long> hashes = new ArrayList<>();
        imageUrls.stream().limit(properties.crawl().imagesPerOffer()).forEach(url -> {
            try {
                BufferedImage image = download(small(url));
                if (image != null) {
                    long hash = DifferenceHash.of(image);
                    if (DifferenceHash.meaningful(hash)) {
                        hashes.add(hash);
                    }
                }
            } catch (IOException | RuntimeException e) {
                log.debug("No fingerprint for {}: {}", url, e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        return hashes;
    }

    static String small(String url) {
        String result = url;
        for (Map.Entry<Pattern, String> version : SMALL_VERSIONS.entrySet()) {
            result = version.getKey().matcher(result).replaceFirst(version.getValue());
        }
        return result;
    }

    private BufferedImage download(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(properties.crawl().requestTimeout())
                .header("User-Agent", properties.userAgent())
                .header("Accept", "image/jpeg,image/webp,image/*;q=0.8")
                .build();
        HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        return response.statusCode() == OK ? ImageIO.read(new ByteArrayInputStream(response.body())) : null;
    }
}
