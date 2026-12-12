package com.smi.intake.auth;

import com.smi.intake.user.constants.UserRole;

import java.io.Serializable;
import java.util.UUID;

public interface ApplicationPrincipal extends Serializable {

    UUID userId();

    String email();

    String displayName();

    UserRole role();
}