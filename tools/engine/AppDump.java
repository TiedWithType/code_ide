import android.content.Context;
import android.content.res.AssetManager;
import com.aor.droidedit.highlighting.base.Mode;
import com.aor.droidedit.highlighting.base.ModeCatalogHandler;
import com.aor.droidedit.highlighting.base.Segment;
import com.aor.droidedit.highlighting.syntax.*;
import com.aor.droidedit.highlighting.util.XMLUtilities;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * Zrzut tokenów silnikiem składni aplikacji (com.aor.droidedit.highlighting z APK po dex2jar), uruchamiany na JVM.
 * Wyjście jak syntax/tools/Dump: „== plik (tryb)”, potem jedna linia źródła = jedna linia „[TYP|tekst]…”.
 * Użycie: java -cp silnik.jar:zaślepki AppDump KATALOG_ASSETS PLIK…  (tryb dobierany jak w aplikacji: nazwa + 1. linia)
 */
public class AppDump {
    public static void main(String[] args) throws Exception {
        File assets = new File(args[0]);
        Context ctx = new Context() {
            final AssetManager am = new AssetManager(assets);
            @Override public AssetManager getAssets() { return am; }
        };
        if (ModeProvider.instance == null) ModeProvider.instance = new ModeProvider();
        XMLUtilities.parseXML(ctx.getAssets().open("syntax/modes/catalog"), new ModeCatalogHandler("modes"));
        StringBuilder out = new StringBuilder();
        if (args.length > 1 && args[1].equals("--all-modes")) {   // każdy tryb na tym samym korpusie (pliki args[2..])
            StringBuilder text = new StringBuilder();
            for (int i = 2; i < args.length; i++) text.append(new String(Files.readAllBytes(new File(args[i]).toPath()), StandardCharsets.UTF_8)).append('\n');
            String[] lines = text.toString().split("\n", -1);
            for (Mode mode : ModeProvider.instance.getModes()) {
                out.append("== * (").append(mode.getName()).append(")\n");
                try {
                    mark(out, mode.getTokenMarker(ctx), java.util.Arrays.asList(lines));
                } catch (RuntimeException e) {
                    out.append("! ").append(e).append('\n');
                }
            }
            System.out.print(out);
            return;
        }
        for (int i = 1; i < args.length; i++) {
            File f = new File(args[i]);
            List<String> lines = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
            Mode mode = ModeProvider.instance.getModeForFile(f.getName(), lines.isEmpty() ? "" : lines.get(0));
            out.append("== ").append(f.getName()).append(" (").append(mode == null ? "-" : mode.getName()).append(")\n");
            if (mode == null) continue;
            mark(out, mode.getTokenMarker(ctx), lines);
        }
        System.out.print(out);
    }

    /** Linie przez TokenMarker jak w aplikacji: Segment nad CharSequence (Segment.set), kontekst z linii do linii. */
    static void mark(StringBuilder out, TokenMarker marker, List<String> lines) {
        TokenMarker.LineContext lc = null;
        DefaultTokenHandler h = new DefaultTokenHandler();
        Segment seg = new Segment();
        for (String line : lines) {
            h.init();
            seg.set(line, 0, line.length());
            lc = marker.markTokens(lc, h, seg);
            for (Token t = h.getTokens(); t != null; t = t.next) {
                if (t.id == Token.END) break;
                out.append('[').append(Token.tokenToString(t.id)).append('|').append(line, t.offset, t.offset + t.length).append(']');
            }
            out.append('\n');
        }
    }
}
