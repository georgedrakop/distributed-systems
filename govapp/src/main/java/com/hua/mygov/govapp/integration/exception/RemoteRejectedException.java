package com.hua.mygov.govapp.integration.exception;

public class RemoteRejectedException extends RuntimeException{
    public RemoteRejectedException(String message, Throwable cause) {
        super(message, cause);
    }
}
