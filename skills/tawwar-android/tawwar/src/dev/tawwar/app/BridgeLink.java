package dev.tawwar.app;

import java.math.BigInteger;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a claude.ai artifact link. The short id at its end is the artifact's UUID in base 58,
 * and the UUID gives the one origin allowed to talk to this app.
 */
final class BridgeLink {
    private static final String B58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
    private static final Pattern LINK = Pattern.compile("https://claude\\.ai/(?:code/)?artifacts?/([A-Za-z0-9_%.-]+)/?(?:[?#].*)?");
    private static final Pattern ID = Pattern.compile("(?:.*-)?([1-9A-HJ-NP-Za-km-z]{16,22})");
    private static final Pattern UID = Pattern.compile("(?:.*-)?([0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12})");

    final String url, origin;

    private BridgeLink(String url, String origin) { this.url = url; this.origin = origin; }

    /** Null when the text is not a link to an artifact. */
    static BridgeLink parse(String s) {
        if (s == null) return null;
        Matcher m = LINK.matcher(s.trim());
        if (!m.matches()) return null;
        String seg = m.group(1), id;
        UUID u;
        Matcher um = UID.matcher(seg), im = ID.matcher(seg);
        if (um.matches()) {
            u = UUID.fromString(um.group(1));
            id = encode(u);
        } else if (im.matches()) {
            id = im.group(1);
            u = decode(id);
            if (u == null) return null;
        } else return null;
        return new BridgeLink("https://claude.ai/artifact/" + id, "https://" + u + ".frame.claudeusercontent.com");
    }

    private static UUID decode(String id) {
        BigInteger n = BigInteger.ZERO, base = BigInteger.valueOf(58);
        for (char c : id.toCharArray()) n = n.multiply(base).add(BigInteger.valueOf(B58.indexOf(c)));
        if (n.bitLength() > 128) return null;
        return new UUID(n.shiftRight(64).longValue(), n.longValue());
    }

    private static String encode(UUID u) {
        BigInteger n = new BigInteger(u.toString().replace("-", ""), 16), base = BigInteger.valueOf(58);
        StringBuilder b = new StringBuilder();
        while (n.signum() > 0) { b.append(B58.charAt(n.mod(base).intValue())); n = n.divide(base); }
        return b.reverse().toString();
    }
}
