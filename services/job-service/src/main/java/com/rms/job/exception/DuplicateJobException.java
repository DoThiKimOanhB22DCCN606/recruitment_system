package com.rms.job.exception;

public class DuplicateJobException extends RuntimeException {
    public DuplicateJobException() {
        super("Tin tuyển dụng trùng với tin đã có của doanh nghiệp");
    }
}
