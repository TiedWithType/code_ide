@file:Suppress("ClassName", "unused")

package com.code.ide

/**
 * List of the resources used from Kotlin; not in the dex. The host tests see these zeros, the build (build_kotlin.sh) turns
 * every field into a constant with its number from public.xml, so the APK has no R classes.
 */
object R {
    object string {
        @JvmField var syntax_default = 0
        @JvmField var external_save_file_first = 0
        @JvmField var external_send_file = 0
        @JvmField var external_preview_broser = 0
        @JvmField var generic_cancel = 0
        @JvmField var remote_connecting = 0
        @JvmField var remote_establishing_connection = 0
        @JvmField var file_management_new_file = 0
        @JvmField var close_without_saving = 0
        @JvmField var save_and_close = 0
        @JvmField var error_connecting = 0
        @JvmField var error_open_failed = 0
        @JvmField var error_open_failed_msg = 0
        @JvmField var error_permission_denied_msg = 0
        @JvmField var error_opening = 0
        @JvmField var file_management_file_exists = 0
        @JvmField var file_management_file_exists_msg = 0
        @JvmField var file_management_overwrite = 0
        @JvmField var error_save_failed = 0
        @JvmField var error_save_failed_msg = 0
        @JvmField var generic_saved = 0
        @JvmField var file_management_file_changed_on_disk = 0
        @JvmField var file_management_file_changed = 0
        @JvmField var generic_reload = 0
        @JvmField var generic_ignore = 0
    }
    object drawable {
        @JvmField var file = 0
        @JvmField var folder = 0
        @JvmField var local = 0
        @JvmField var recent = 0
    }
    object id {
        @JvmField var icon1 = 0
        @JvmField var text1 = 0
    }
    object layout {
        @JvmField var toast_layout = 0
        @JvmField var item_row = 0
    }
}
