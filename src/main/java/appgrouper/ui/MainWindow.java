package appgrouper.ui;

import appgrouper.core.GroupManager;
import appgrouper.core.Startup;
import appgrouper.model.*;
import appgrouper.win32.*;

import com.formdev.flatlaf.FlatClientProperties;

import java.awt.*;
import java.awt.event.*;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.swing.*;

/** The app's own window: creates groups and lists the existing ones. */
public final class MainWindow extends JFrame {
    private static final int WIDTH = 340, HEIGHT = 460;

    private final GroupManager manager;
    private final JPanel list = new JPanel();
    private final JTextField name = new JTextField();
    private final Map<Group, JPanel> cards = new LinkedHashMap<>();
    private final Map<Member, JLabel> rows = new HashMap<>();
    private Rect bounds;
    private Group dropTarget;

    /** @param bounds where it was last, in physical pixels, or null */
    public MainWindow(GroupManager manager, Rect bounds) {
        super("App Grouper");
        this.manager = manager;
        this.bounds = bounds;
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setIconImages(Icons.app());
        setSize(WIDTH, HEIGHT);
        setMinimumSize(new Dimension(280, 220));
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { manager.mainWindowClosing(); }
        });

        name.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Name of the new group");
        name.getAccessibleContext().setAccessibleName("Name of the new group");
        JButton create = new JButton("New group");
        create.addActionListener(e -> newGroup());
        getRootPane().setDefaultButton(create); // so Enter in the name field works too
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.add(create);
        buttons.add(button("⋯", "Options", e -> options((JComponent) e.getSource())));
        JPanel head = new JPanel(new BorderLayout());
        head.setBorder(BorderFactory.createEmptyBorder(12, 12, 10, 6));
        head.add(name);
        head.add(buttons, BorderLayout.EAST);

        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.setBorder(BorderFactory.createEmptyBorder(0, 12, 12, 12));
        JPanel top = new JPanel(new BorderLayout());
        top.add(list, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(top, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        JPanel root = new JPanel(new BorderLayout());
        root.add(head, BorderLayout.NORTH);
        root.add(scroll);
        setContentPane(root);
    }

    /** Shows the window for the first time, where it was last or in the middle of the main monitor. */
    public void open() {
        setLocationRelativeTo(null);
        setVisible(true);
        Theme.titleBar(Win32Api.handleOf(this));
        if (Screens.reachable(bounds)) WindowMover.placeOwn(this, bounds);
    }

    /** Brings the window back after it was closed, minimized or covered. */
    public void reveal() {
        setVisible(true);
        setExtendedState(getExtendedState() & ~ICONIFIED);
        WindowMover.bringForward(Win32Api.handleOf(this));
        name.requestFocusInWindow();
    }

    /** The position to save, in physical pixels. */
    public Rect savedBounds() {
        if (isVisible() && getExtendedState() == NORMAL) bounds = WindowCatalog.rawBounds(Win32Api.handleOf(this));
        return bounds;
    }

    // ---- content ------------------------------------------------------------------------------------------------

    public void refresh() {
        list.removeAll();
        cards.clear();
        rows.clear();
        for (Group g : manager.groups()) {
            JPanel card = card(g);
            cards.put(g, card);
            list.add(card);
            list.add(Box.createVerticalStrut(4));
        }
        if (cards.isEmpty()) {
            JLabel hint = new JLabel("<html><body style='width:210px'>Type a name and press <b>New group</b>. An empty window opens; drag your apps into it.</html>");
            hint.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
            hint.setForeground(UIManager.getColor("Label.disabledForeground"));
            list.add(hint);
        }
        list.revalidate();
        list.repaint();
    }

    /** Cheaper than a full refresh, as some terminals change their title many times a second. */
    public void titleChanged(Member m) {
        JLabel l = rows.get(m);
        if (l == null) return;
        l.setText(m.title);
        l.setToolTipText(plainTip(m.title));
    }

    private JPanel card(Group g) {
        boolean on = g == manager.active();
        JPanel card = new JPanel() {
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
            @Override protected void paintComponent(Graphics g0) {
                super.paintComponent(g0);
                if (!on) return;
                g0.setColor(Theme.ACCENT);
                g0.fillRect(0, 0, 3, getHeight());
            }
        };
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setAlignmentX(LEFT_ALIGNMENT);
        Color bg = UIManager.getColor("Panel.background"), fg = UIManager.getColor("Label.foreground");
        card.setBackground(g == dropTarget ? Theme.ACCENT : Theme.mix(bg, fg, on ? 0.14 : 0.05));
        card.setBorder(BorderFactory.createEmptyBorder(5, 9, 6, 4));
        card.addMouseListener(clicks(g, null));
        JLabel name = row(g.name, null);
        name.setFont(name.getFont().deriveFont(Font.BOLD));
        name.addMouseListener(clicks(g, null));
        card.add(name);
        for (Member m : g.members()) {
            JLabel l = row(m.open() ? m.title : m.title + " (not open)", Icons.of(m.exePath));
            if (!m.open()) l.setForeground(UIManager.getColor("Label.disabledForeground"));
            l.addMouseListener(clicks(g, m));
            rows.put(m, l);
            card.add(l);
        }
        return card;
    }

    private static JLabel row(String text, Icon icon) {
        JLabel l = new JLabel(icon, SwingConstants.LEADING);
        l.putClientProperty("html.disable", true); // window titles must never be treated as markup
        l.setText(text);
        l.setToolTipText(plainTip(text));
        l.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        l.setAlignmentX(LEFT_ALIGNMENT);
        l.setPreferredSize(new Dimension(WIDTH - 50, 22));
        l.setMinimumSize(new Dimension(0, 22));
        l.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        return l;
    }

    /** Swing renders tooltips that start with an html tag, so leave those out. */
    static String plainTip(String s) {
        return s == null || s.regionMatches(true, 0, "<html", 0, 5) ? null : s;
    }

    private MouseAdapter clicks(Group g, Member m) {
        return new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isRightMouseButton(e)) menu(g, e);
                else if (m != null && !m.open()) manager.open(g, m);
                else manager.activate(g, m);
            }
        };
    }

    private void menu(Group g, MouseEvent e) {
        JPopupMenu menu = new JPopupMenu();
        addGroupItems(menu, g);
        menu.show(e.getComponent(), e.getX(), e.getY());
    }

    /** The actions on a whole group; also used by the group's own window. */
    void addGroupItems(JPopupMenu menu, Group g) {
        menu.add("Rename group…").addActionListener(x -> {
            String name = Dialogs.text("Rename group", "Name", g.name);
            if (name != null && manager.groups().contains(g)) manager.rename(g, name);
        });
        JMenuItem open = menu.add("Open missing apps");
        open.setEnabled(g.members().stream().anyMatch(m -> !m.open()));
        open.addActionListener(x -> manager.openMissing(g));
        JMenuItem save = menu.add("Save as template…");
        save.setEnabled(!g.members().isEmpty());
        save.addActionListener(x -> {
            String name = Dialogs.text("Save as template", "Template name", g.name);
            if (name != null) manager.saveAsTemplate(g, name);
        });
        menu.addSeparator();
        menu.add("Close group…").addActionListener(x -> manager.askClose(g));
    }

    private void newGroup() {
        String typed = name.getText().strip();
        name.setText("");
        manager.create(typed.isEmpty() ? manager.unusedName() : typed, null, null);
    }

    private void newFromTemplate() {
        try {
            Dialogs.NewGroup n = Dialogs.newGroup(manager.store().loadTemplates(), name.getText().strip());
            if (n == null) return;
            name.setText("");
            manager.create(n.name(), n.folder(), n.template());
        } catch (IOException e) {
            Dialogs.error("Could not read the templates.\n" + e.getMessage());
        }
    }

    private void options(JComponent from) {
        JPopupMenu menu = new JPopupMenu();
        menu.add("New group from template…").addActionListener(e -> newFromTemplate());
        menu.add("Edit templates").addActionListener(e -> {
            try {
                manager.store().loadTemplates(); // creates the file if needed
                new ProcessBuilder("notepad.exe", manager.store().templatesFile().toString()).start();
            } catch (IOException x) {
                Dialogs.error("Could not open the templates.\n" + x.getMessage());
            }
        });
        if (Startup.available()) {
            JCheckBoxMenuItem start = new JCheckBoxMenuItem("Start when I sign in", Startup.enabled());
            start.addActionListener(e -> Startup.set(start.isSelected()));
            menu.add(start);
        }
        menu.addSeparator();
        menu.add("Exit (windows stay open)").addActionListener(e -> manager.quit());
        menu.show(from, 0, from.getHeight());
    }

    private static JButton button(String text, String tip, ActionListener action) {
        JButton b = new JButton(text);
        b.setToolTipText(tip);
        b.getAccessibleContext().setAccessibleName(tip);
        b.putClientProperty("JButton.buttonType", "toolBarButton");
        b.setFont(b.getFont().deriveFont(16f));
        b.setFocusable(false);
        b.addActionListener(action);
        return b;
    }

    // ---- drag and drop ------------------------------------------------------------------------------------------

    /** The group listed at a physical screen position, or null. */
    public Group groupAt(Point p) {
        for (var e : cards.entrySet())
            if (e.getValue().isShowing() && Screens.physical(e.getValue()).contains(p.x, p.y)) return e.getKey();
        return null;
    }

    public void highlight(Group g) {
        if (dropTarget == g) return;
        dropTarget = g;
        refresh();
    }
}
