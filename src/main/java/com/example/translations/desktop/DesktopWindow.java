package com.example.translations.desktop;

import com.example.translations.api.admin.service.AdminService;
import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.data.service.DataService;
import com.example.translations.api.order.service.OrderService;
import com.example.translations.api.security.DatabaseSession;
import com.example.translations.api.security.PasswordPolicy;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

public class DesktopWindow extends JFrame {
    private final DatabaseSession session;
    private final DataService dataService;
    private final OrderService orderService;
    private final AdminService adminService;
    private final JLabel status = new JLabel(" ");
    private final JPanel content = new JPanel(new BorderLayout());
    private boolean busy;

    public DesktopWindow(
            DatabaseSession session,
            DataService dataService,
            OrderService orderService,
            AdminService adminService,
            Runnable onClose
    ) {
        super("Бюро переводов");
        this.session = session;
        this.dataService = dataService;
        this.orderService = orderService;
        this.adminService = adminService;
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(920, 590));
        setSize(1180, 730);
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout());
        root.add(content, BorderLayout.CENTER);
        status.setBorder(BorderFactory.createEmptyBorder(7, 14, 7, 14));
        root.add(status, BorderLayout.SOUTH);
        setContentPane(root);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                if (!busy) {
                    session.logout();
                    dispose();
                    onClose.run();
                }
            }
        });
        showLogin();
    }

    private void showLogin() {
        JPanel login = Dialogs.form();
        login.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Вход в бюро переводов"),
                BorderFactory.createEmptyBorder(12, 16, 12, 16)));
        JComboBox<String> users = new JComboBox<>(new String[]{DatabaseSession.ADMIN, DatabaseSession.READER});
        JPasswordField password = new JPasswordField(23);
        JButton signIn = new JButton("Войти");
        Dialogs.field(login, 0, "Пользователь PostgreSQL", users);
        Dialogs.field(login, 1, "Пароль", password);
        Dialogs.field(login, 2, "", signIn);
        signIn.addActionListener(event -> {
            String username = (String) users.getSelectedItem();
            char[] secret = password.getPassword();
            password.setText("");
            run("Вход в систему…", () -> {
                try {
                    session.login(username, secret);
                    return null;
                } finally {
                    Arrays.fill(secret, '\0');
                }
            }, result -> showWorkspace());
        });

        JPanel center = new JPanel(new GridBagLayout());
        center.add(login);
        replaceContent(center);
        status.setText(session.database() + "  ·  " + session.host() + ":" + session.port());
        getRootPane().setDefaultButton(signIn);
        password.requestFocusInWindow();
    }

    private void showWorkspace() {
        JTabbedPane tabs = new JTabbedPane();
        RelationPanel tables = new RelationPanel(this, dataService, session.isAdmin(), Relation.ORDERS,
                Relation.TARGETS, Relation.PARTICIPANTS, Relation.CLIENTS, Relation.LEADS, Relation.TRANSLATORS,
                Relation.NOTARIES, Relation.LANGUAGES, Relation.TYPES, Relation.FORMATS);
        RelationPanel reports = new RelationPanel(this, dataService, false, Relation.DETAILS,
                Relation.STATUSES, Relation.OVERDUE, Relation.WORKLOAD, Relation.TARGET_REPORT);
        tabs.addTab("Данные", tables);
        tabs.addTab("Представления", reports);
        if (session.isAdmin()) {
            tabs.addTab("Операции с заказами", new OrderPanel(this, orderService));
            tabs.addTab("Администрирование", new AdminPanel(this, adminService, dataService));
        }
        tabs.addChangeListener(event -> {
            if (tabs.getSelectedComponent() instanceof RelationPanel relation) {
                relation.reload();
            } else if (tabs.getSelectedComponent() instanceof AdminPanel administration) {
                administration.refreshAudit();
            }
        });

        JLabel user = new JLabel(session.username() + "  ·  "
                + (session.isAdmin() ? "Администратор" : "Только чтение"));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton changePassword = new JButton("Сменить пароль");
        changePassword.addActionListener(event -> changePassword());
        JButton logout = new JButton("Выйти");
        logout.addActionListener(event -> {
            session.logout();
            showLogin();
        });
        actions.add(changePassword);
        actions.add(logout);

        JPanel header = new JPanel(new BorderLayout());
        header.setBorder(BorderFactory.createEmptyBorder(12, 14, 10, 14));
        header.add(user, BorderLayout.WEST);
        header.add(actions, BorderLayout.EAST);

        JPanel workspace = new JPanel(new BorderLayout());
        workspace.add(header, BorderLayout.NORTH);
        workspace.add(tabs, BorderLayout.CENTER);
        replaceContent(workspace);
        getRootPane().setDefaultButton(null);
        tables.reload();
    }

    private void changePassword() {
        char[] password = Dialogs.newPassword(this, PasswordPolicy.RULES);
        if (password != null) {
            run("Смена пароля…", () -> {
                try {
                    session.changePassword(password);
                    return null;
                } finally {
                    Arrays.fill(password, '\0');
                }
            }, result -> notice("Пароль изменён."));
        }
    }

    void notice(String message) {
        status.setText(message);
    }

    <T> void run(String message, Callable<T> work, Consumer<T> success) {
        if (busy) {
            return;
        }
        busy = true;
        notice(message);
        setEnabled(false);
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return work.call();
            }

            @Override
            protected void done() {
                busy = false;
                setEnabled(true);
                try {
                    T result = get();
                    notice(" ");
                    success.accept(result);
                } catch (ExecutionException exception) {
                    notice("Операция не выполнена");
                    Dialogs.showError(DesktopWindow.this, exception.getCause());
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    private void replaceContent(JComponent component) {
        content.removeAll();
        content.add(component, BorderLayout.CENTER);
        content.revalidate();
        content.repaint();
    }
}
