package com.code.ide.preview

/** Komunikaty podglądu danych (JSON, CSV): „pokazano x z y”, błąd w wierszu i kolumnie, pusty dokument. */
class PreviewTexts(val part: (Int, Int) -> String, val error: (Int, Int) -> String, val empty: String) {
    internal companion object {
        /** Strona bez skryptów, obrazów i sieci. */
        fun page(style: String, body: CharSequence) = "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
            "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; style-src 'unsafe-inline'\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>$style</style></head><body>$body</body></html>"
    }
}
