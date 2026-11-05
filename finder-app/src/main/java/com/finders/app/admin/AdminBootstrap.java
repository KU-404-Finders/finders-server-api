package com.finders.app.admin;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "admin.bootstrap.enabled", havingValue = "true")
public class AdminBootstrap implements ApplicationRunner {
    private final AdminProvisioningService provisioning;
    private final String email;
    private final String name;
    private final String password;
    public AdminBootstrap(AdminProvisioningService provisioning,
                          @Value("${admin.bootstrap.email:}") String email,
                          @Value("${admin.bootstrap.name:관리자}") String name,
                          @Value("${admin.bootstrap.password:}") String password) {
        this.provisioning = provisioning; this.email = email; this.name = name; this.password = password;
    }
    @Override public void run(ApplicationArguments args) { provisioning.provision(email, name, password); }
}
