package com.aor.droidedit.fs.exception;
public class FSException extends Exception {
    public enum REASON { AUTH, UNKNOWN, NOTFOUND, PERMISSION, CANCELED }
    public FSException(String message, REASON reason) { super(message); }
    public FSException(REASON reason) {}
    public REASON getReason() { return null; }
}
