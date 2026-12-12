package com.aor.droidedit.highlighting.syntax;
import com.aor.droidedit.highlighting.base.Segment;
public class TokenMarker {
    public static class LineContext {}
    public LineContext markTokens(LineContext prev, TokenHandler handler, Segment line) { return prev; }
}
