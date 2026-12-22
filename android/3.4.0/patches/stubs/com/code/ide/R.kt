@file:Suppress("ClassName", "unused")

package com.code.ide

/**
 * List of the resources used from Kotlin; not in the dex. The host tests see these zeros, the build (build_kotlin.sh) turns
 * every field into a constant with its number from public.xml, so the APK has no R classes.
 */
object R {
    object drawable {
        @JvmField var recent = 0
        @JvmField var file = 0
        @JvmField var folder = 0
        @JvmField var local = 0
    }

    object layout {
        @JvmField var toast_layout = 0
    }
}
