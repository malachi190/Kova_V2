package com.kova.identity.infrastructure;

import com.kova.identity.application.AdminProvisioning;
import com.kova.identity.application.AdminProvisioning.AdminCredentials;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * One-off command line tasks, run with the {@code cli} profile (no web server starts):
 * <pre>
 * ./mvnw -q -Pcreate-admin                      (asks for the email)
 * ./mvnw -q -Pcreate-admin -Demail=you@kova.ng  (the Maven profile in pom.xml)
 * </pre>
 * Prints the generated password and the authenticator secret once. They are not stored in plain text
 * anywhere, so copy them before closing the terminal.
 */
@Component
@Profile("cli")
class AdminCli implements ApplicationRunner {

    private final AdminProvisioning provisioning;
    private final ApplicationContext context;

    AdminCli(AdminProvisioning provisioning, ApplicationContext context) {
        this.provisioning = provisioning;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) {
        int exitCode = execute(args);
        System.exit(SpringApplication.exit(context, () -> exitCode));
    }

    int execute(ApplicationArguments args) {
        List<String> commands = args.getNonOptionArgs();
        if (commands.size() != 1 || !commands.getFirst().equals("create-admin")) {
            System.err.println("Usage: create-admin [--email=<email>]   (asks for the email when it's left out)");
            return 2;
        }
        String email = args.containsOption("email") ? args.getOptionValues("email").getFirst().strip() : "";
        if (email.isEmpty()) {
            email = ask("Admin email: ");
        }
        if (email.isEmpty()) {
            System.err.println("No email given; nothing created.");
            return 2;
        }
        try {
            AdminCredentials admin = provisioning.createAdmin(email);
            System.out.println("""

                    Admin created. Shown once; copy these now.
                      Email:      %s
                      Password:   %s
                      TOTP key:   %s
                      TOTP link:  %s
                    Add the key to an authenticator app (Google Authenticator, 1Password, Authy...).
                    """.formatted(admin.email(), admin.password(), admin.totpSecret(), admin.otpauthUri()));
            return 0;
        } catch (RuntimeException e) {
            System.err.println("Could not create admin: " + e.getMessage());
            return 1;
        }
    }

    /** Reads one line from the terminal; empty when there is no input (e.g. run from a script). */
    private static String ask(String question) {
        System.out.print(question);
        System.out.flush();
        try {
            String line = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
            return line == null ? "" : line.strip();
        } catch (IOException e) {
            return "";
        }
    }
}
