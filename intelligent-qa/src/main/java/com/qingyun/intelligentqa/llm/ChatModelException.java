package com.qingyun.intelligentqa.llm;

/**
 * 模型调用失败，带对外可展示的错误码与文案。
 */
public class ChatModelException extends RuntimeException {

    private final String code;

    public ChatModelException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
