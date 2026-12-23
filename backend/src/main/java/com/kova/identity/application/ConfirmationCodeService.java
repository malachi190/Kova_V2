package com.kova.identity.application;

import com.kova.identity.api.ConfirmationCodes;
import com.kova.identity.domain.OtpPurpose;
import com.kova.identity.infrastructure.UserRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
class ConfirmationCodeService implements ConfirmationCodes {

    private final OtpService otp;
    private final UserRepository users;

    ConfirmationCodeService(OtpService otp, UserRepository users) {
        this.otp = otp;
        this.users = users;
    }

    @Override
    public void send(Action action, UUID userId) {
        String email = users.findById(userId).orElseThrow().email();
        otp.sendByEmail(purpose(action), userId.toString(), email);
    }

    @Override
    public void verify(Action action, UUID userId, String code) {
        otp.verify(purpose(action), userId.toString(), code);
    }

    private static OtpPurpose purpose(Action action) {
        return switch (action) {
            case WITHDRAWAL -> OtpPurpose.WITHDRAWAL;
            case PAYOUT_CHANGE -> OtpPurpose.PAYOUT_CHANGE;
        };
    }
}
