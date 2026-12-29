package com.code.ide.util

/** Adresy, pliki i foldery aplikacji. Plik z apply.py --config; zmiany tylko w patches/config.json. */
object Config {
    const val REPOSITORY = "TiedWithType/code_ide"
    const val APK = "Code.IDE.apk"
    const val UPDATE = "update.json"
    const val PROGRAMS = "https://github.com/TiedWithType/"

    object Assets {
        const val BUN = "bun"
        const val EMMET = "emmet/emmet.js"
        const val EXTENSIONS = "extensions.bin"
        const val FONTS = "fonts"
        const val HELP = "help.bin"
        const val ICONS = "icons.bin"
        const val MODES = "syntax/modes.bin"
        const val TEXTS = "texts"
        const val TOOLS = "tools/host.html"
    }

    object Extensions {
        const val FOLDER = "extensions"
        const val CONFIG = "config.json"
        const val LIST = "files.json"
        const val CERTIFICATE = "code_ide.crt"
        const val MANIFEST = "manifest.json"
        const val PACK = "pack.bin"
        const val GUIDE = "README.md"
    }

    object Storage {
        const val EXTENSIONS = "extensions"
    }
}
