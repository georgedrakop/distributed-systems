package com.hua.mygov.govapp.integration.exception;

public class RemoteUnavailableException  extends RuntimeException{
    public RemoteUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
