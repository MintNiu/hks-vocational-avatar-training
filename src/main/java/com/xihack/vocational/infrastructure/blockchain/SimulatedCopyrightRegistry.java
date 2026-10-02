package com.xihack.vocational.infrastructure.blockchain;

import com.xihack.vocational.application.port.out.CopyrightRegistry;
import org.springframework.stereotype.Component;

/**
 * 可运行的确权演示适配器。
 *
 * <p>交易编号由内容哈希派生，保证演示可复现；接入真实链时只需替换该适配器。</p>
 */
@Component
public class SimulatedCopyrightRegistry implements CopyrightRegistry {

    @Override
    public Registration register(String contentHash) {
        String shortHash = contentHash.substring(0, Math.min(24, contentHash.length()));
        return new Registration("SIMCHAIN-COPYRIGHT-" + shortHash);
    }
}
