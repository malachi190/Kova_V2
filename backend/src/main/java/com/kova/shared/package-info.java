/**
 * Shared kernel: money, IDs, public refs, error format, time, outbox and messaging.
 * Open module: every other module may use it. It must never depend on another module.
 */
@ApplicationModule(displayName = "Shared kernel", type = ApplicationModule.Type.OPEN)
package com.kova.shared;

import org.springframework.modulith.ApplicationModule;
