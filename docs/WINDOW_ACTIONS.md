# Window actions for mascot packs

Window commands in Agent Tools look for the corresponding behavior on the addressed mascot. You can also run these behaviors from the mascot's normal behavior menu. Window Interaction must be enabled for that image set.

| Behavior | WindowOperation |
| --- | --- |
| MinimizeWindow | Minimize |
| MaximizeWindow | Maximize |
| RestoreWindow | Restore |
| CloseWindow | Close |
| MoveWindowToMonitor | Monitor |
| SnapWindowLeft | Left |
| SnapWindowRight | Right |
| SnapWindowTop | Top |
| SnapWindowBottom | Bottom |
| CenterWindow | Center |

Declare a behavior with `Frequency="0"` and a matching named action sequence. An agent command binds the chosen window before starting the behavior. For a behavior invoked directly, the prepare action uses the foreground window. The apply action checks that the mascot has reached the same window and that its target point is still within reach.

~~~xml
<Action Name="MinimizeWindow" Type="Sequence" Loop="false">
    <Action Type="Embedded" Class="com.group_finity.mascot.action.WindowAction"
            WindowPhase="Prepare" WindowOperation="Minimize"/>
    <Action Type="Select">
        <Action Type="Sequence" Condition="#{mascot.getWindowActionPoint() != null}">
            <ActionReference Name="Jumping" TargetX="${mascot.getWindowActionPoint().x}"
                             TargetY="${mascot.getWindowActionPoint().y}" Duration="240"/>
            <Action Type="Embedded" Class="com.group_finity.mascot.action.WindowAction"
                    WindowPhase="Apply" WindowOperation="Minimize"/>
            <ActionReference Name="Fall"/>
        </Action>
    </Action>
</Action>
~~~

The prepare phase supplies the caption button position for minimize, maximize, restore and close, and a title-bar point for moves. Packs can choose their own jump, approach and press animations. For manual monitor moves, set `WindowMonitor` on the prepare step. It defaults to `other`. A voice or chat request can specify its own destination.

Restore acts on a visible maximized window. A minimized window has no visible caption to approach. Close uses the normal Windows close request, so an app can show its save prompt. Voice and chat require an explicit request to close a window, such as “close this window” or “close the Notepad window.”
