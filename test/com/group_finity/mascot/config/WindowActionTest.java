package com.group_finity.mascot.config;

/** Classify the action graph, independent of a pack's behavior and action names. */
public final class WindowActionTest {
    public static void main(String[] args) throws Exception {
        var pack = ConfigurationSplashTest.load("""
            <ActionList>
              <Action Name="Approach" Type="Embedded" Class="com.group_finity.mascot.action.Jump"/>
              <Action Name="Lift" Type="Embedded" Class="com.group_finity.mascot.action.FallWithIE"/>
              <Action Name="Custom" Type="Sequence">
                <ActionReference Name="Approach"/>
                <ActionReference Name="Lift"/>
              </Action>
              <Action Name="Alternatives" Type="Select">
                <ActionReference Name="Custom"/>
                <ActionReference Name="Approach"/>
              </Action>
              <Action Name="AllCarry" Type="Select">
                <ActionReference Name="Custom"/>
                <Action Type="Embedded" Class="com.group_finity.mascot.action.JumpWithIE"/>
              </Action>
              <Action Name="ThrowIEFromLeft" Type="Sequence">
                <ActionReference Name="Approach"/>
              </Action>
            </ActionList>
            """);
        assert pack.getActionBuilderFor("Custom").requiresMovableWindow();
        assert pack.getActionBuilderFor("AllCarry").requiresMovableWindow();
        assert !pack.getActionBuilderFor("Alternatives").requiresMovableWindow();
        assert !pack.getActionBuilderFor("ThrowIEFromLeft").requiresMovableWindow();
    }
}
