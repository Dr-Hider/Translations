package com.example.translations;

import com.example.translations.api.admin.service.AdminService;
import com.example.translations.api.user.service.UserService;
import com.example.translations.api.admin.service.BackupScheduleService;
import com.example.translations.api.admin.service.ReplicaService;
import com.example.translations.api.data.service.DataService;
import com.example.translations.api.order.service.OrderService;
import com.example.translations.api.security.DatabaseSession;
import com.example.translations.api.security.PasswordProvisioning;
import com.example.translations.desktop.DesktopWindow;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import java.sql.SQLException;
import java.util.Arrays;

@SpringBootApplication
public class TranslationsApplication {
    public static void main(String[] args) {
        boolean provisionPasswords = Arrays.asList(args).contains("--provision-passwords");
        SpringApplication application = new SpringApplication(TranslationsApplication.class);
        application.setHeadless(provisionPasswords);
        var context = application.run(args);
        DatabaseSession session = context.getBean(DatabaseSession.class);
        if (provisionPasswords) {
            try (context) {
                PasswordProvisioning.run(session);
            } catch (IllegalArgumentException | IllegalStateException | SQLException exception) {
                System.err.println(exception.getMessage());
                System.exit(1);
            }
            return;
        }

        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (ReflectiveOperationException | UnsupportedLookAndFeelException ignored) {
                // Swing already has a default look and feel.
            }
            DesktopWindow window = new DesktopWindow(session, context.getBean(DataService.class),
                    context.getBean(OrderService.class), context.getBean(AdminService.class),
                    context.getBean(ReplicaService.class), context.getBean(BackupScheduleService.class),
                    context.getBean(UserService.class), context::close);
            window.setVisible(true);
        });
    }
}
