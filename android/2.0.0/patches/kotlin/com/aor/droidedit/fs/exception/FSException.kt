package com.aor.droidedit.fs.exception

class FSException : Exception {
    private val mReason: REASON

    constructor(reason: REASON) : super() {
        mReason = reason
    }

    constructor(message: String?, reason: REASON) : super(message) {
        mReason = reason
    }

    val reason: REASON get() = mReason

    enum class REASON { AUTH, UNKNOWN, NOTFOUND, PERMISSION, CANCELED }

    companion object {
        private const val serialVersionUID = 7920673373638193589L
    }
}
