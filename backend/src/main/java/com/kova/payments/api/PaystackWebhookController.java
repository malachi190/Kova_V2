package com.kova.payments.api;

import com.kova.payments.application.WebhookIntake;
import com.kova.payments.application.WebhookIntake.Outcome;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** Paystack calls this. Public; trusted only through the signature. Set this URL in the Paystack dashboard. */
@RestController
@Hidden
class PaystackWebhookController {

    private final WebhookIntake intake;

    PaystackWebhookController(WebhookIntake intake) {
        this.intake = intake;
    }

    @PostMapping("/api/v1/payments/paystack/webhook")
    ResponseEntity<Void> receive(@RequestBody byte[] body,
                                 @RequestHeader(name = "x-paystack-signature", required = false) String signature) {
        Outcome outcome = intake.receive(body, signature);
        return outcome == Outcome.BAD_SIGNATURE ? ResponseEntity.status(401).build() : ResponseEntity.ok().build();
    }
}
