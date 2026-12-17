package appgrouper.model;

import java.util.List;

/**
 * How to open an app and recognise its window.
 *
 * @param exe         executable name of the process that ends up owning the window, e.g. {@code chrome.exe}
 * @param command     command line; {@code ${folder}} is replaced by the group's folder
 * @param windowClass window class to require, or null for any
 */
public record AppSpec(String exe, List<String> command, String windowClass) {
    public List<String> commandFor(String folder) {
        String dir = folder == null || folder.isBlank() ? System.getProperty("user.home") : folder;
        return command.stream().map(c -> c.replace("${folder}", dir)).toList();
    }

    public boolean matches(String exeName, String className) {
        return exe.equalsIgnoreCase(exeName) && (windowClass == null || windowClass.equals(className));
    }
}
