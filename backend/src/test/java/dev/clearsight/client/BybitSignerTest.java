package dev.clearsight.client;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BybitSignerTest {

    @Test
    void fixedVectorMatchesExpectedHex() {
        BybitSigner signer = new BybitSigner("ignored-master-secret-not-used-here");
        String signature = signer.sign(
                "bybit-sign-test-vector",
                "1700000000000",
                "mk_sbx_vector",
                "5000",
                "{\"orderId\":\"1900000000000004821\"}");

        assertThat(signature).isEqualTo("f814c9f54403d1c1b6f1c54ba2a3cc4b0c045fa84476edf5e91dba969c60bfa1");
    }
}
