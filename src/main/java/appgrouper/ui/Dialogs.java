package appgrouper.ui;

import appgrouper.core.StateStore.Template;

import appgrouper.win32.Win32Api;

import java.awt.*;
import java.io.File;
import java.util.List;

import javax.swing.*;

/** All modal dialogs. They stay on top, since member windows could otherwise cover them. */
public final class Dialogs {
    public enum Close { CLOSE_WINDOWS, UNGROUP, CANCEL }

    public record NewGroup(String name, String folder, Template template) {}

    private Dialogs() {}

    /** Shows a message later, so that the caller is not held up by a modal dialog. */
    public static void error(String message) { SwingUtilities.invokeLater(() -> errorNow(message)); }

    public static void errorNow(String message) {
        show(null, new JOptionPane(message, JOptionPane.WARNING_MESSAGE), "App Grouper");
    }

    public static Close closeGroup(Window owner, String name, long open) {
        String[] options = {"Close windows", "Ungroup", "Cancel"};
        JOptionPane pane = new JOptionPane("What should happen to the " + (open == 1 ? "window" : open + " windows")
                + " in “" + name + "”?\nUngroup leaves them open.",
                JOptionPane.QUESTION_MESSAGE, JOptionPane.DEFAULT_OPTION, null, options, options[2]);
        show(owner, pane, "Close group");
        return options[0].equals(pane.getValue()) ? Close.CLOSE_WINDOWS
                : options[1].equals(pane.getValue()) ? Close.UNGROUP : Close.CANCEL;
    }

    /** Asks for a line of text; null if cancelled or blank. */
    public static String text(String title, String label, String initial) {
        JTextField field = new JTextField(initial, 28);
        field.selectAll();
        return ask(title, form(label, field), field) && !field.getText().isBlank() ? field.getText().strip() : null;
    }

    public static NewGroup newGroup(List<Template> templates, String initialName) {
        if (templates.isEmpty()) {
            errorNow("There are no templates. Right-click a group to save it as one.");
            return null;
        }
        JTextField name = new JTextField(initialName, 28), folder = new JTextField(System.getProperty("user.home"));
        JComboBox<Template> template = new JComboBox<>(templates.toArray(Template[]::new));
        JButton browse = new JButton("Browse…");
        JPanel folderRow = new JPanel(new BorderLayout(6, 0));
        folderRow.add(folder);
        folderRow.add(browse, BorderLayout.EAST);
        browse.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser(folder.getText());
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (chooser.showOpenDialog(folderRow) == JFileChooser.APPROVE_OPTION)
                folder.setText(chooser.getSelectedFile().getPath());
        });
        JPanel form = form("Name", name, "Template", template, "Folder for apps", folderRow);
        while (ask("New group from template", form, name)) {
            String dir = folder.getText().strip();
            if (name.getText().isBlank()) errorNow("Give the group a name.");
            else if (!new File(dir).isDirectory()) errorNow("This folder does not exist:\n" + dir);
            else return new NewGroup(name.getText().strip(), dir, (Template) template.getSelectedItem());
        }
        return null;
    }

    private static JPanel form(Object... labelsAndFields) {
        JPanel p = new JPanel(new GridBagLayout());
        for (int i = 0; i < labelsAndFields.length; i += 2) {
            JLabel label = new JLabel((String) labelsAndFields[i]);
            JComponent field = (JComponent) labelsAndFields[i + 1];
            label.setLabelFor(field);
            p.add(label, new GridBagConstraints(0, i, 1, 1, 0, 0, GridBagConstraints.WEST, GridBagConstraints.NONE,
                    new Insets(4, 0, 4, 12), 0, 0));
            p.add(field, new GridBagConstraints(1, i, 1, 1, 1, 0, GridBagConstraints.WEST, GridBagConstraints.HORIZONTAL,
                    new Insets(4, 0, 4, 0), 0, 0));
        }
        return p;
    }

    private static boolean ask(String title, JComponent content, JComponent focus) {
        JOptionPane pane = new JOptionPane(content, JOptionPane.PLAIN_MESSAGE, JOptionPane.OK_CANCEL_OPTION) {
            @Override public void selectInitialValue() {
                super.selectInitialValue(); // makes OK the default button, but also focuses it
                focus.requestFocusInWindow();
            }
        };
        show(null, pane, title);
        return Integer.valueOf(JOptionPane.OK_OPTION).equals(pane.getValue());
    }

    private static void show(Window owner, JOptionPane pane, String title) {
        JDialog d = pane.createDialog(owner, title);
        d.setIconImages(Icons.app());
        d.setAlwaysOnTop(true);
        Theme.titleBar(Win32Api.handleOf(d));
        if (owner == null) { // centre on the monitor in use
            Rectangle b = MouseInfo.getPointerInfo().getDevice().getDefaultConfiguration().getBounds();
            d.setLocation(b.x + (b.width - d.getWidth()) / 2, b.y + (b.height - d.getHeight()) / 3);
        }
        d.setVisible(true);
        d.dispose();
    }
}
