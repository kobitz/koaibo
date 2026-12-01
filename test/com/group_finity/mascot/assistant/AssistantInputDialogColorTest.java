package com.group_finity.mascot.assistant;

import java.awt.Color;

/** Input colors must remain legible in both dark and light themes, headless. */
public final class AssistantInputDialogColorTest
{
    public static void main( final String[] args )
    {
        if( !Color.WHITE.equals( AssistantInputDialog.readableTextColor( new Color( 25, 31, 42 ) ) ) )
            throw new AssertionError( "dark theme requires white text" );
        if( !Color.BLACK.equals( AssistantInputDialog.readableTextColor( new Color( 245, 245, 245 ) ) ) )
            throw new AssertionError( "light theme requires black text" );
        System.out.println( "AssistantInputDialogColorTest OK" );
    }
}
