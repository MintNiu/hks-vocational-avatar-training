package com.xihack.vocational.application.port.out;

/**
 * 版权确权服务端口。
 *
 * <p>当前默认实现使用可验证的内容哈希模拟链上登记，后续可以替换为企业指定的存证服务。</p>
 */
public interface CopyrightRegistry {

    Registration register(String contentHash);

    record Registration(String transactionId) {
    }
}
