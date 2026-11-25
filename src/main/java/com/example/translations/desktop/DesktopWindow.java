package com.example.translations.desktop;

import com.example.translations.api.admin.service.AdminService;
import com.example.translations.api.admin.service.BackupScheduleService;
import com.example.translations.api.admin.service.ReplicaService;
import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.data.service.DataService;
import com.example.translations.api.order.service.OrderService;
import com.example.translations.api.security.DatabaseSession;
import com.example.translations.api.security.PasswordPolicy;
import com.example.translations.api.security.UserProfile;
import com.example.translations.api.user.service.UserService;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

public class DesktopWindow extends JFrame {
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(DesktopWindow.class);
    private final DatabaseSession session;
    private final DataService dataService;
    private final OrderService orderService;
    private final AdminService adminService;
    private final ReplicaService replicaService;
    private final BackupScheduleService scheduleService;
    private final UserService userService;
    private final JLabel status = new JLabel(" ");
    private final JPanel content = new JPanel(new BorderLayout());
    private boolean busy;

    public DesktopWindow(
            DatabaseSession session,
            DataService dataService,
            OrderService orderService,
            AdminService adminService,
            ReplicaService replicaService,
            BackupScheduleService scheduleService,
            UserService userService,
            Runnable onClose
    ) {
        super("Бюро переводов");
        DesktopStyle.install();
        this.session = session;
        this.dataService = dataService;
        this.orderService = orderService;
        this.adminService = adminService;
        this.replicaService = replicaService;
        this.scheduleService = scheduleService;
        this.userService = userService;
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(1110, 650));
        setSize(1360, 820);
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout());
        root.add(content, BorderLayout.CENTER);
        status.setForeground(DesktopStyle.MUTED);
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
        JPanel login = DesktopStyle.surface(new BorderLayout(0, 22));
        login.setBorder(BorderFactory.createCompoundBorder(login.getBorder(),
                BorderFactory.createEmptyBorder(28, 30, 30, 30)));
        login.setPreferredSize(new Dimension(405, 355));
        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.add(DesktopStyle.label("Вход в систему", 27, Font.BOLD, DesktopStyle.INK));
        heading.add(Box.createVerticalStrut(6));
        heading.add(DesktopStyle.label("Введите логин и пароль.", 14, Font.PLAIN, DesktopStyle.MUTED));
        login.add(heading, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridLayout(0, 1, 0, 5));
        form.setOpaque(false);
        JTextField loginName = new JTextField(23);
        JPasswordField password = new JPasswordField(23);
        JButton signIn = DesktopStyle.button("Войти", true);
        form.add(DesktopStyle.label("Логин", 13, Font.BOLD, DesktopStyle.INK));
        form.add(loginName);
        form.add(DesktopStyle.label("Пароль", 13, Font.BOLD, DesktopStyle.INK));
        form.add(password);
        login.add(form, BorderLayout.CENTER);
        login.add(signIn, BorderLayout.SOUTH);
        signIn.addActionListener(event -> {
            String username = loginName.getText();
            char[] secret = password.getPassword();
            password.setText("");
            run("Вход в систему…", "Не удалось войти. Попробуйте снова или обратитесь к администратору.", () -> {
                try {
                    session.login(username, secret);
                    return null;
                } finally {
                    Arrays.fill(secret, '\0');
                }
            }, result -> showWorkspace());
        });

        JPanel brand = new JPanel(new GridBagLayout());
        brand.setBackground(DesktopStyle.NAVY);
        JPanel words = new JPanel();
        words.setOpaque(false);
        words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
        words.add(DesktopStyle.label("Бюро переводов", 36, Font.BOLD, DesktopStyle.WHITE));
        words.add(Box.createVerticalStrut(10));
        words.add(DesktopStyle.label("Заказы, сроки и команда", 17, Font.PLAIN, new Color(0xBCCBE4)));
        brand.add(words);

        JPanel center = new JPanel(new GridBagLayout());
        center.add(login);
        JPanel layout = new JPanel(new GridLayout(1, 2));
        layout.add(brand);
        layout.add(center);
        replaceContent(layout);
        notice(" ");
        getRootPane().setDefaultButton(signIn);
        SwingUtilities.invokeLater(loginName::requestFocusInWindow);
    }

    private void showWorkspace() {
        UserProfile current = session.profile();
        OrdersPanel orders = new OrdersPanel(this, dataService, orderService, current);
        RelationPanel clients = new RelationPanel(this, dataService, current, Relation.CLIENTS);
        RelationPanel team = new RelationPanel(this, dataService, current, Relation.TRANSLATORS,
                Relation.LEADS, Relation.NOTARIES);
        RelationPanel catalog = new RelationPanel(this, dataService, current, Relation.LANGUAGES,
                Relation.TYPES, Relation.FORMATS);
        RelationPanel workload = new RelationPanel(this, dataService, current, Relation.WORKLOAD);

        JPanel sidebar = new JPanel(new BorderLayout());
        sidebar.setBackground(DesktopStyle.NAVY);
        sidebar.setPreferredSize(new Dimension(235, 1));
        sidebar.setBorder(BorderFactory.createEmptyBorder(24, 15, 16, 15));
        JPanel menu = new JPanel();
        menu.setOpaque(false);
        menu.setLayout(new BoxLayout(menu, BoxLayout.Y_AXIS));
        JLabel name = DesktopStyle.label("Бюро переводов", 19, Font.BOLD, DesktopStyle.WHITE);
        name.setAlignmentX(Component.LEFT_ALIGNMENT);
        menu.add(name);
        menu.add(Box.createVerticalStrut(26));
        sidebar.add(menu, BorderLayout.NORTH);

        JLabel profile = DesktopStyle.label(current.toString(),
                13, Font.BOLD, new Color(0xCCD9EE));
        JPanel account = new JPanel(new GridLayout(0, 1, 0, 7));
        account.setOpaque(false);
        account.add(DesktopStyle.label(session.username(), 13, Font.PLAIN, new Color(0xCCD9EE)));
        account.add(profile);
        JButton accountButton = navigationButton("Мой профиль");
        accountButton.addActionListener(event -> {
            JPopupMenu options = new JPopupMenu();
            JMenuItem password = new JMenuItem("Сменить пароль");
            password.addActionListener(action -> changePassword());
            JMenuItem logout = new JMenuItem("Выйти");
            logout.addActionListener(action -> {
                session.logout();
                showLogin();
            });
            options.add(password);
            options.add(logout);
            options.show(accountButton, 0, -options.getPreferredSize().height);
        });
        account.add(accountButton);
        sidebar.add(account, BorderLayout.SOUTH);

        JPanel workspace = new JPanel(new BorderLayout(0, 18));
        workspace.setBorder(BorderFactory.createEmptyBorder(20, 22, 8, 22));
        JLabel title = DesktopStyle.label("", 29, Font.BOLD, DesktopStyle.INK);
        workspace.add(title, BorderLayout.NORTH);
        JPanel pages = new JPanel(new CardLayout());
        workspace.add(pages, BorderLayout.CENTER);
        ButtonGroup selected = new ButtonGroup();
        addPage(menu, pages, selected, title, "Заказы", orders, orders::reload);
        addPage(menu, pages, selected, title, "Заказчики", clients, clients::reload);
        addPage(menu, pages, selected, title, "Команда", team, team::reload);
        addPage(menu, pages, selected, title, "Справочники", catalog, catalog::reload);
        addPage(menu, pages, selected, title, Relation.WORKLOAD.toString(), workload, workload::reload);
        if (current == UserProfile.ADMIN) {
            menu.add(Box.createVerticalStrut(15));
            AdminPanel administration = new AdminPanel(this, adminService, dataService, replicaService, scheduleService, userService);
            addPage(menu, pages, selected, title, "Администрирование", administration, administration::refreshSelectedTab);
        }

        JPanel layout = new JPanel(new BorderLayout());
        layout.add(sidebar, BorderLayout.WEST);
        layout.add(workspace, BorderLayout.CENTER);
        replaceContent(layout);
        getRootPane().setDefaultButton(null);
        selected.getElements().nextElement().doClick();
    }

    private void addPage(JPanel menu, JPanel pages, ButtonGroup group, JLabel title,
                         String name, JComponent content, Runnable refresh) {
        JToggleButton button = new JToggleButton(name);
        styleNavigation(button);
        group.add(button);
        menu.add(button);
        menu.add(Box.createVerticalStrut(5));
        pages.add(content, name);
        button.addActionListener(event -> {
            title.setText(name);
            ((CardLayout) pages.getLayout()).show(pages, name);
            refresh.run();
        });
    }

    private JButton navigationButton(String label) {
        JButton button = new JButton(label);
        styleNavigation(button);
        return button;
    }

    private void styleNavigation(AbstractButton button) {
        button.setBorder(BorderFactory.createEmptyBorder(10, 11, 10, 9));
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        button.setForeground(new Color(0xEDF3FF));
        button.setFont(DesktopStyle.font(14, Font.BOLD));
        button.setContentAreaFilled(false);
        button.setOpaque(true);
        button.setBackground(DesktopStyle.NAVY);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.getModel().addChangeListener(event -> button.setBackground(
                button.isSelected() ? new Color(0x304C7C)
                        : button.getModel().isRollover() ? new Color(0x243B60) : DesktopStyle.NAVY));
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
        run(message, "Не удалось выполнить действие. Попробуйте снова. Если проблема повторится, "
                + "обратитесь к администратору.", work, success);
    }

    <T> void run(String message, String fallback, Callable<T> work, Consumer<T> success) {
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
                    notice("Действие не выполнено");
                    LOGGER.warn("Desktop action failed: {}", message, exception.getCause());
                    Dialogs.showError(DesktopWindow.this, exception.getCause(), fallback);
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
