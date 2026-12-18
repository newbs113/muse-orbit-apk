import com.musegalaxy.wrapper.TokenTextParser;

/** JVM unit tests for the Penggunaan/Usage parser (ID + EN). */
public class TokenTextParserTest {
    private static int passed;
    private static int failed;

    private static void check(String name, boolean ok, String detail) {
        if (ok) {
            passed++;
            System.out.println("PASS " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name + " -> " + detail);
        }
    }

    public static void main(String[] args) {
        // Indonesian block as seen on Joe's Alpha (12% used).
        TokenTextParser.Result id = TokenTextParser.parse(
                "Penggunaan\nPaket gratis\n12% digunakan\n"
                        + "Batas mingguan diatur ulang pada 18 Des\n"
                        + "Token tambahan\n0% digunakan (sisa 31 token)\n"
                        + "Tidak pernah kedaluwarsa", null);
        check("id parsed", id != null, "null");
        if (id != null) {
            check("id plan", "gratis".equals(id.plan), id.plan);
            check("id pct", "12".equals(id.pct), id.pct);
            check("id reset", id.reset.contains("18"), id.reset);
            check("id addPct", "0".equals(id.addPct), id.addPct);
            check("id addLeft", "31".equals(id.addLeft), id.addLeft);
        }

        // English block.
        TokenTextParser.Result en = TokenTextParser.parse(
                "Usage\nPower plan\n75% of weekly limit used\n"
                        + "Weekly limit resets on Jan 5\n"
                        + "Additional tokens\n10% used, 1 M tokens left",
                null);
        check("en parsed", en != null, "null");
        if (en != null) {
            check("en plan", "Power".equals(en.plan), en.plan);
            check("en pct", "75".equals(en.pct), en.pct);
            check("en reset", en.reset.contains("Jan 5"), en.reset);
            check("en addPct", "10".equals(en.addPct), en.addPct);
            check("en addLeft", en.addLeft.startsWith("1"),
                    en.addLeft);
        }

        // Additional percent must not become main percent.
        TokenTextParser.Result order = TokenTextParser.parse(
                "Token tambahan\n90% digunakan (sisa 5 token)\n"
                        + "Penggunaan\nPaket gratis 20% digunakan", null);
        check("order pct", order != null && "20".equals(order.pct),
                order == null ? "null" : order.pct);

        // Percent-left variant.
        TokenTextParser.Result left = TokenTextParser.parse(
                "Usage\n27% left of weekly limit", null);
        check("left pct", left != null && "73".equals(left.pct),
                left == null ? "null" : left.pct);

        // Meter fallback.
        TokenTextParser.Result meter = TokenTextParser.parse(
                "Penggunaan\nPaket gratis", "12|0|100|Batas mingguan");
        check("meter pct", meter != null && "12".equals(meter.pct),
                meter == null ? "null" : meter.pct);

        // Chat text with unrelated percent must not parse.
        TokenTextParser.Result chat = TokenTextParser.parse(
                "Halo, baterai HPku 42% nih", null);
        check("chat rejected", chat == null,
                chat == null ? "" : chat.pct);

        // Empty / plan-only rejected (navigation keeps trying).
        check("empty rejected",
                TokenTextParser.parse("", null) == null, "");
        check("plan-only rejected",
                TokenTextParser.parse("Paket gratis", null) == null,
                "");

        System.out.println(passed + "/" + (passed + failed) + " PASS");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
