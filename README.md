# App Grouper

Groups Windows apps by task. Each group is one named window holding, say, a terminal, a folder, a browser and an editor.
A small main window creates and lists them. Anything you do not group, such as Slack or Outlook, is left alone.

## Run

`dist\AppGrouper\AppGrouper.exe`. Build it with `package.cmd` (needs JDK 25 and Maven; the result needs neither).

## Use

| To | Do this |
|---|---|
| Create a group | Type a name in the main window and press **New group**. An empty window with that name opens |
| Add a window | Drag it by its title bar into the group window and drop it on one of the marked places: the middle adds a tab; left, right, top or bottom splits the pane |
| Add it without aiming | Drop it on the group's tabs or title bar, or on the group in the main window |
| Move a window over a group without adding it | Hold **Ctrl** while dropping |
| Rearrange | Drag a grouped window to another place in the group |
| Remove a window | Drag it out of the group window, or right-click its tab |
| Resize panes | Drag the border between them |
| Switch group | Click it in the main window or taskbar, or click or Alt-Tab to any of its windows |
| Rename, save as template, close | Right-click the group in the main window, or the tab bar in the group's own window |
| New group from a template, edit templates, start at sign-in, exit | **⋯** in the main window |

Closing the main window leaves the groups working. To get it back, start App Grouper again, or right-click a tab and
choose "Show App Grouper". The app ends when the last of its windows is closed.

Exiting leaves all windows open, and starting again picks them up. After a reboot the groups come back with their
layout; click a pane, or use "Open missing apps", to start the apps again.

Settings are in `%APPDATA%\AppGrouper`. In `templates.json`, `${folder}` stands for the group's folder, and `exe` is the
process that ends up owning the window (`WindowsTerminal.exe` for `wt.exe`). `${chromeProfile}` is the Chrome profile used
last; replace it with a folder name such as `Profile 2` (see `chrome://version`) to always use that one.

## Limits

- Grouped windows keep their own title bars and taskbar buttons.
- Windows running as administrator can only be grouped if App Grouper also runs as administrator.
- Virtual desktops are not handled specially.

## How it works

Windows are never embedded or hidden, only moved, stacked and minimized, so a crash cannot lose one.

- `WinEvents` listens for windows being moved, focused, minimized, renamed or closed.
- `GroupManager` owns all state, on the Swing thread, and reacts to those events.
- `LayoutEngine` turns a group's tree of splits into rectangles; `WindowMover` puts the windows there.
- `RaiseGuard` stops a frame from raising itself when clicked, which would cover the windows lying over it.

Tests: `mvn test`, and `sh e2e.sh C:/scratch/folder`, which uses real windows. It takes over the mouse for about two
minutes, so leave the computer alone meanwhile; it stops if you move the mouse.
