package com.tang.missu.exception.http;

// 	等待超时异常
public class CacheBusyException extends HttpException {
    public CacheBusyException() {
        this.code = 30004;
        this.httpStatusCode = 503;
    }
}
