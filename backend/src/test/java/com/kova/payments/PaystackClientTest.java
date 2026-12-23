package com.kova.payments;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.kova.payments.api.PaymentGateway.ChargeStatus;
import com.kova.payments.api.PaymentGateway.RefundStatus;
import com.kova.payments.api.PaymentProviderException;
import com.kova.payments.api.PaystackFees;
import com.kova.payments.api.PayoutGateway;
import com.kova.payments.api.PayoutGateway.TransferStatus;
import com.kova.payments.infrastructure.PaystackClient;
import com.kova.shared.money.Money;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The Paystack client against WireMock: request shape, answer parsing, retry-safety. */
class PaystackClientTest {

    WireMockServer paystack;
    PaystackClient client;

    @BeforeEach
    void start() {
        paystack = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        paystack.start();
        client = new PaystackClient(paystack.baseUrl(), "sk_test_x", JsonMapper.builder().build());
    }

    @AfterEach
    void stop() {
        paystack.stop();
    }

    @Test
    void initializeSendsOurReferenceAndAmountInKobo() {
        paystack.stubFor(post("/transaction/initialize")
                .withHeader("Authorization", equalTo("Bearer sk_test_x"))
                .withRequestBody(equalToJson("{\"email\":\"a@b.ng\",\"amount\":2612500,\"reference\":\"ord-1\"}", true, true))
                .willReturn(okJson("{\"status\":true,\"data\":{\"authorization_url\":\"https://checkout.paystack.com/abc\",\"reference\":\"ord-1\"}}")));
        assertThat(client.initialize("ord-1", Money.ofKobo(2_612_500), "a@b.ng", "https://kova/x").authorizationUrl())
                .isEqualTo("https://checkout.paystack.com/abc");
    }

    @Test
    void verifyParsesAmountFeesAndStatus() {
        paystack.stubFor(get("/transaction/verify/ord-1").willReturn(okJson("""
                {"status":true,"data":{"id":42,"status":"success","reference":"ord-1","amount":2612500,"fees":49188,
                 "currency":"NGN","channel":"bank_transfer","paid_at":"2026-12-17T10:00:00.000Z"}}""")));
        var charge = client.verify("ord-1");
        assertThat(charge.status()).isEqualTo(ChargeStatus.SUCCESS);
        assertThat(charge.amount()).isEqualTo(Money.ofKobo(2_612_500));
        assertThat(charge.fees()).isEqualTo(Money.ofKobo(49_188));
        assertThat(charge.paidAt()).isEqualTo(Instant.parse("2026-12-17T10:00:00Z"));
        assertThat(charge.providerId()).isEqualTo("42");
    }

    @Test
    void unknownReferenceIsNotFoundAndAbandonedIsPending() {
        paystack.stubFor(get("/transaction/verify/nope").willReturn(aResponse().withStatus(400)
                .withBody("{\"status\":false,\"message\":\"Transaction reference not found\"}")));
        paystack.stubFor(get("/transaction/verify/left").willReturn(okJson(
                "{\"status\":true,\"data\":{\"status\":\"abandoned\",\"amount\":100,\"currency\":\"NGN\"}}")));
        assertThat(client.verify("nope").status()).isEqualTo(ChargeStatus.NOT_FOUND);
        assertThat(client.verify("left").status()).isEqualTo(ChargeStatus.PENDING);
    }

    @Test
    void serverErrorsAndOutagesAreRetryableExceptions() {
        paystack.stubFor(get("/transaction/verify/x").willReturn(aResponse().withStatus(502)));
        assertThatThrownBy(() -> client.verify("x")).isInstanceOf(PaymentProviderException.class);
        paystack.stop();
        assertThatThrownBy(() -> client.verify("x")).isInstanceOf(PaymentProviderException.class);
        paystack.start();
    }

    void paidWithRefunds(String refunds) {
        paystack.stubFor(get("/transaction/verify/chk-2").willReturn(okJson(
                "{\"status\":true,\"data\":{\"id\":77,\"status\":\"success\",\"amount\":900000,\"currency\":\"NGN\"}}")));
        paystack.stubFor(get("/refund?perPage=100&transaction=77").willReturn(okJson("{\"status\":true,\"data\":[" + refunds + "]}")));
        paystack.stubFor(post("/refund").willReturn(okJson("{\"status\":true,\"data\":{\"id\":900,\"status\":\"pending\"}}")));
    }

    @Test
    void refundReusesTheOneMadeForTheSameOrder() {
        paidWithRefunds("{\"id\":556,\"status\":\"pending\",\"merchant_note\":\"Kova order KV-BBBBBB: x\"},"
                + "{\"id\":555,\"status\":\"processed\",\"merchant_note\":\"Kova order KV-AAAAAA: x\"}");
        var refund = client.refund("chk-2", "KV-AAAAAA", Money.ofNaira(5_000), "note");
        assertThat(refund.id()).isEqualTo("555");
        assertThat(refund.status()).isEqualTo(RefundStatus.PROCESSED);
        paystack.verify(0, postRequestedFor(urlEqualTo("/refund")));
    }

    @Test
    void anotherOrdersRefundOrAFailedOneIsNotReused() {
        paidWithRefunds("{\"id\":556,\"status\":\"processed\",\"merchant_note\":\"Kova order KV-BBBBBB: x\"},"
                + "{\"id\":555,\"status\":\"failed\",\"merchant_note\":\"Kova order KV-AAAAAA: x\"}");
        var refund = client.refund("chk-2", "KV-AAAAAA", Money.ofNaira(5_000), "note");
        assertThat(refund.id()).isEqualTo("900");
        paystack.verify(1, postRequestedFor(urlEqualTo("/refund")));
    }

    @Test
    void duplicateTransferReferenceReportsTheFirstTransfer() {
        paystack.stubFor(post("/transfer").willReturn(aResponse().withStatus(400)
                .withBody("{\"status\":false,\"message\":\"Duplicate Transfer Reference\"}")));
        paystack.stubFor(get("/transfer/verify/w-1").willReturn(okJson("{\"status\":true,\"data\":{\"status\":\"success\"}}")));
        assertThat(client.transfer("w-1", Money.ofNaira(5_000), "RCP_1", "Kova payout")).isEqualTo(TransferStatus.SUCCESS);
    }

    @Test
    void fees() {
        assertThat(PaystackFees.collection(Money.ofNaira(2_000))).isEqualTo(Money.ofNaira(30));        // ₦100 waived
        assertThat(PaystackFees.collection(Money.ofNaira(26_125))).isEqualTo(Money.ofKobo(49_188));    // 1.5% + ₦100
        assertThat(PaystackFees.collection(Money.ofNaira(1_000_000))).isEqualTo(Money.ofNaira(2_000)); // cap
        assertThat(PayoutGateway.cost(Money.ofNaira(5_000))).isEqualTo(Money.ofNaira(10));
        assertThat(PayoutGateway.cost(Money.ofNaira(25_000))).isEqualTo(Money.ofNaira(75));
        assertThat(PayoutGateway.cost(Money.ofNaira(60_000))).isEqualTo(Money.ofNaira(100));
    }
}
