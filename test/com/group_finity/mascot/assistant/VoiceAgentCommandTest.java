package com.group_finity.mascot.assistant;

/** Regression: a spoken wake name must not hide a deterministic window command. */
public final class VoiceAgentCommandTest
{
    private static void command( final String spoken, final String name, final String alias,
                                 final String operation, final String target )
    {
        final String text = AssistantReplies.voiceCommandText( spoken, name, alias );
        final java.util.List<String[]> intents = AgentIntent.parse( text );
        if( intents.size() != 1 || !"window".equals( intents.get( 0 )[ 0 ] )
            || !operation.equals( intents.get( 0 )[ 1 ] ) || !target.equals( intents.get( 0 )[ 2 ] ) )
            throw new AssertionError( spoken + " -> " + text + " -> " + intents.size() + " intents" );
    }

    public static void main( final String[] args )
    {
        command( "hey hornet minimize this window", "Hornet", "ho", "minimize", "" );
        command( "Hornet, maximize Chrome!", "Hornet", "ho", "maximize", "chrome" );
        command( "hey ho restore this window", "Hornet", "ho", "restore", "" );
        command( "minimize this window", "Hornet", null, "minimize", "" );
        if( !AgentIntent.parse( AssistantReplies.voiceCommandText( "hey hornet how are you?", "Hornet", null ) ).isEmpty() )
            throw new AssertionError( "Conversation was mistaken for a command" );
        System.out.println( "VoiceAgentCommandTest OK" );
    }
}
