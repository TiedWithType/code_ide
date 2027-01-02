package com.code.ide.fonts

/**
 * NERD-FONTS: czcionki z ikonami (github.com/ryanoasis/nerd-fonts), wpis `nerdfonts:<Rodzina>[:<grubość>[:italic]]`; pobieranie
 * i przechowywanie wspólne z [GoogleFonts]. Zawsze odmiana Mono (ikony na szerokość znaku), z jednego wydania ([TAG]):
 * nazwy folderów i plików nie są tam regularne, więc [INDEX] opisuje je dla tej wersji (test: suma SHA-256 wszystkich adresów).
 */
internal object NerdFonts {
    const val PREFIX = "nerdfonts:"
    /** Iosevka ma 13 MB. */
    const val MAX_BYTES = 16 * 1024 * 1024
    private const val TAG = "v3.4.0"
    private const val D = '$'

    /**
     * Wiersz: folder, nazwa pliku (`*` = .otf), podfolder (`.` = brak; na końcu `$` = nazwa odmiany „BoldItalic”, `-` = „Bold-Italic”,
     * `~` = „Extra-Light-Italic”), grubości zwykłe/kursywy (setki), wyjątki `<setki>[i][=podfolder][:odmiana]`.
     * Nazwa folderu wskazuje pierwszy jego wiersz (Meslo → MesloLGM).
     */
    private val INDEX = """
Meslo MesloLGM M/- 47/47
Gohu GohuFontuni14 uni-14 4/
MPlus M+1Code M_Plus_1_code 1234567/
ProFont ProFontIIx profontiix 4/
BigBlueTerminal BigBlueTermPlus . 4/
Noto NotoSansM Sans-Mono 123456789/
3270 3270 Regular 4/
Agave Agave . 47/
AnonymousPro AnonymicePro - 47/47
AurulentSansMono AurulentSansM* . 4/
BigBlueTerminal BigBlueTerm437 . 4/
BitstreamVeraSansMono BitstromWera ${D} 47/47 4i:Oblique 7i=Bold-Italic:BoldOblique
IBMPlexMono BlexMono Mono 1234567/1234567
CascadiaCode CaskaydiaCove . 23467/23467
CodeNewRoman CodeNewRoman* ${D} 47/4
ComicShannsMono ComicShannsMono* . 47/
Cousine Cousine ${D} 47/47
DaddyTimeMono DaddyTimeMono . 4/
DejaVuSansMono DejaVuSansM ${D} 47/47 4i:Oblique 7i=Bold-Italic:BoldOblique
DroidSansMono DroidSansM* . 4/
EnvyCodeR EnvyCodeR . 47/4
FantasqueSansMono FantasqueSansM - 47/47
FiraCode FiraCode ${D} 34567/
FiraMono FiraMono* ${D} 457/
Go-Mono GoMono - 47/47
Gohu GohuFont11 11 4/
Gohu GohuFont14 14 4/
Gohu GohuFontuni11 uni-11 4/
Hack Hack ${D} 47/47
Hasklig Hasklug* ~ 2345679/2345679 6=Semibold 6i=Semibold-Italic
Hermit Hurmit* - 347/347
Inconsolata Inconsolata . 47/
InconsolataGo InconsolataGo ${D} 47/
InconsolataLGC InconsolataLGC . 47/47
Iosevka Iosevka . 123456789/123456789 9:Heavy 9i:HeavyItalic
IosevkaTerm IosevkaTerm . 123456789/123456789 9:Heavy 9i:HeavyItalic
JetBrainsMono JetBrainsMono Ligatures/${D} 12345678/12345678
JetBrainsMono JetBrainsMonoNL NoLigatures/${D} 12345678/12345678
Lekton Lekton ${D} 47/4
Lilex Lilex . 12457/12457
LiberationMono LiterationMono . 47/47
MPlus M+CodeLat50 M_Plus_code_latin50 1234567/
MPlus M+CodeLat60 M_Plus_code_latin60 1234567/
Meslo MesloLGL L/- 47/47
Meslo MesloLGLDZ L-DZ/- 47/47
Meslo MesloLGMDZ M-DZ/- 47/47
Meslo MesloLGS S/- 47/47
Meslo MesloLGSDZ S-DZ/- 47/47
Monofur Monofur ${D} 47/4
Monoid Monoid ${D} 47/4
Mononoki Mononoki - 47/47
Noto NotoMono Mono 4/
OpenDyslexic OpenDyslexicM* Mono-Regular 4/
Overpass OverpassM* Mono/~ 3467/
ProFont ProFontWindows ProFontWinTweaked 4/
ProggyClean ProggyClean Regular 4/
ProggyClean ProggyCleanCE Latin2 4/
ProggyClean ProggyCleanSZ SlashedZero 4/
RobotoMono RobotoMono - 134567/134567
SourceCodePro SauceCodePro . 2345679/2345679
ShareTechMono ShureTechMono . 4/
SpaceMono SpaceMono - 47/47
Terminus Terminess . 47/47
UbuntuMono UbuntuMono - 47/47 4i=Regular-Italic
VictorMono VictorMono ~ 1234567/1234567
iA-Writer iMWritingMono Mono/${D} 47/47
"""
    private val STYLES = listOf("", "Thin", "ExtraLight", "Light", "Regular", "Medium", "SemiBold", "Bold", "ExtraBold", "Black")

    class Family(row: String) {
        private val f = row.split(' ')
        val folder = f[0]
        val file = f[1].removeSuffix("*")
        private val extension = if (f[1].endsWith("*")) "otf" else "ttf"

        fun has(weight: Int, italic: Boolean) = '0' + weight / 100 in f[3].split('/')[if (italic) 1 else 0]

        /** Ścieżka pliku w repozytorium; null, gdy nie ma tej grubości albo kursywy. */
        fun path(weight: Int, italic: Boolean): String? {
            if (!has(weight, italic)) return null
            val id = "${weight / 100}" + if (italic) "i" else ""
            val other = f.drop(4).firstOrNull { it.takeWhile { c -> c != '=' && c != ':' } == id }.orEmpty()
            val style = if (italic && weight == 400) "Italic" else STYLES[weight / 100] + if (italic) "Italic" else ""
            val dir = if ('=' in other) other.substringAfter('=').substringBefore(':') else when (f[2].last()) {
                '.' -> ""
                '$' -> f[2].dropLast(1) + style
                '-' -> f[2].dropLast(1) + style.replace(Regex("(?<=.)Italic$"), "-Italic")
                '~' -> f[2].dropLast(1) + style.replace(Regex("(?<=[a-z])(?=[A-Z])"), "-")
                else -> f[2]
            }
            val name = if (':' in other) other.substringAfter(':') else style
            return listOf(folder, dir, "${file}NerdFontMono-$name.$extension").filter { it.isNotEmpty() }.joinToString("/")
        }
    }

    internal val families: List<Family> by lazy { INDEX.trim().lines().map(::Family) }

    private fun key(s: String) = s.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '+' }

    /** Rodzina po nazwie pliku albo folderu, bez spacji i wielkości liter: „Source Code Pro” = „SauceCodePro”; null = nie ma. */
    fun find(name: String): Family? {
        val k = key(name).removeSuffix("mono").removeSuffix("nerdfont").ifEmpty { return null }
        val names = setOf(key(name), k, k + "mono", k + "m")   // część plików ma skrót: NotoSansM, OverpassM
        return names.firstNotNullOfOrNull { n -> families.firstOrNull { key(it.file) == n } ?: families.firstOrNull { key(it.folder) == n } }
    }

    fun url(path: String) = "https://raw.githubusercontent.com/ryanoasis/nerd-fonts/$TAG/patched-fonts/" + path.replace("+", "%2B")
}
