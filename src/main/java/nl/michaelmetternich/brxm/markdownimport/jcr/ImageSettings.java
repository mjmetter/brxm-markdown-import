package nl.michaelmetternich.brxm.markdownimport.jcr;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.jcr.Node;
import javax.jcr.NodeIterator;
import javax.jcr.Property;
import javax.jcr.RepositoryException;
import javax.jcr.Session;
import javax.jcr.Value;

import org.hippoecm.frontend.plugins.gallery.imageutil.ImageUtils.ScalingStrategy;
import org.hippoecm.frontend.plugins.gallery.imageutil.ScalingParameters;
import org.hippoecm.frontend.plugins.gallery.processor.ScalingGalleryProcessor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import nl.michaelmetternich.brxm.markdownimport.image.ImageRules;

/**
 * The CMS's own image settings, read once at startup: the upload rules of the image validation service and
 * the sizes of the variants (thumbnail and any custom ones) of the gallery processor. With these, an imported
 * image is checked and scaled exactly like an upload in the CMS editor.
 */
public record ImageSettings(ImageRules rules, Map<String, ScalingParameters> variants) {

    private static final Logger log = LoggerFactory.getLogger(ImageSettings.class);

    static final String VALIDATION = "/hippo:configuration/hippo:frontend/cms/cms-services/imageValidationService";
    static final String PROCESSOR = "/hippo:configuration/hippo:frontend/cms/cms-services/galleryProcessorService";

    /** brXM's defaults, used when the settings can't be read. */
    public static final ImageSettings DEFAULT = new ImageSettings(ImageRules.DEFAULT,
            Map.of("hippogallery:thumbnail", new ScalingParameters(60, 60, false),
                    "hippogallery:original", new ScalingParameters(0, 0, false)));

    public static ImageSettings read(Session session) {
        try {
            ImageRules rules = ImageRules.DEFAULT;
            if (session.nodeExists(VALIDATION)) {
                Node n = session.getNode(VALIDATION);
                rules = ImageRules.fromSettings(strings(n, "extensions.allowed"), string(n, "max.file.size"),
                        string(n, "max.width"), string(n, "max.height"));
            }
            Map<String, ScalingParameters> variants = new LinkedHashMap<>(DEFAULT.variants());
            if (session.nodeExists(PROCESSOR)) {
                for (NodeIterator it = session.getNode(PROCESSOR).getNodes(); it.hasNext(); ) {
                    Node v = it.nextNode();
                    variants.put(v.getName(), scaling(v));
                }
            }
            return new ImageSettings(rules, Map.copyOf(variants));
        } catch (RepositoryException | RuntimeException e) {
            log.warn("Could not read the CMS image settings; using brXM's defaults", e);
            return DEFAULT;
        }
    }

    /** A fresh processor with these variants: the class the CMS editor uses for uploads. */
    ScalingGalleryProcessor processor() {
        ScalingGalleryProcessor processor = new ScalingGalleryProcessor();
        variants.forEach(processor::addScalingParameters);
        return processor;
    }

    private static ScalingParameters scaling(Node v) throws RepositoryException {
        int width = (int) number(string(v, "width"), 0);
        int height = (int) number(string(v, "height"), 0);
        boolean upscaling = Boolean.parseBoolean(string(v, "upscaling"));
        boolean cropping = Boolean.parseBoolean(string(v, "cropping"));
        float compression = (float) number(string(v, "compression"), 1.0);
        return new ScalingParameters(width, height, upscaling, cropping, strategy(string(v, "optimize")), compression);
    }

    /** The names the CMS's gallery processor plugin accepts for {@code optimize}. */
    static ScalingStrategy strategy(String optimize) {
        if (optimize == null) {
            return ScalingStrategy.QUALITY;
        }
        return switch (optimize.trim().toLowerCase(Locale.ROOT)) {
            case "auto" -> ScalingStrategy.AUTO;
            case "speed" -> ScalingStrategy.SPEED;
            case "speed.and.quality" -> ScalingStrategy.SPEED_AND_QUALITY;
            case "best.quality" -> ScalingStrategy.BEST_QUALITY;
            default -> ScalingStrategy.QUALITY;
        };
    }

    private static double number(String text, double fallback) {
        try {
            return text == null || text.isBlank() ? fallback : Double.parseDouble(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String string(Node n, String name) throws RepositoryException {
        if (!n.hasProperty(name)) {
            return null;
        }
        Property p = n.getProperty(name);
        return p.isMultiple() ? (p.getValues().length == 0 ? null : p.getValues()[0].getString()) : p.getString();
    }

    private static List<String> strings(Node n, String name) throws RepositoryException {
        if (!n.hasProperty(name)) {
            return null;
        }
        Property p = n.getProperty(name);
        List<String> values = new ArrayList<>();
        if (p.isMultiple()) {
            for (Value value : p.getValues()) {
                values.add(value.getString());
            }
        } else {
            values.add(p.getString());
        }
        return values;
    }
}
