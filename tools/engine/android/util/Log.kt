package android.util

/** Zaślepka JVM: błędy silnika na stderr. */
object Log {
    @JvmStatic fun e(tag: String?, msg: String?): Int { System.err.println("$tag: $msg"); return 0 }
    @JvmStatic fun e(tag: String?, msg: String?, t: Throwable?): Int { System.err.println("$tag: $msg $t"); return 0 }
}
