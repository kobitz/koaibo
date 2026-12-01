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
        command( "Hey, Hornet, can you minimize this window?", "Hornet", "ho", "minimize", "" );
        command( "Um, hey, Hornet! Can you minimize this window?", "Hornet", "ho", "minimize", "" );
        command( "Hey, Ko, minimize my window.", "Hornet", "ko", "minimize", "" );
        command( "Hey, Hornet, minimize the window.", "Hornet", "ko", "minimize", "" );
        command( "Hornet, maximize Chrome!", "Hornet", "ho", "maximize", "chrome" );
        command( "hey ho restore this window", "Hornet", "ho", "restore", "" );
        command( "minimize this window", "Hornet", null, "minimize", "" );
        mediaToggle( "hey hornet can you play/pause this video" );
        mediaToggle( "Hornet, play or pause the video" );
        mediaToggle( "hey hornet toggle playback" );
        mediaToggle( "hey hornet pause/play it" );
        videoCommand( "hey hornet play this video", "play" );
        videoCommand( "hey hornet pause the video", "pause" );
        videoCommand( "hornet, resume this video", "play" );
        if( !AssistantReplies.voiceCommandText( "Hey, Korea, minimize this window", "Hornet", "ko" )
            .equals( "Hey, Korea, minimize this window" ) )
            throw new AssertionError( "A wake alias matched inside another word" );
        if( !AgentIntent.parse( AssistantReplies.voiceCommandText( "hey hornet how are you?", "Hornet", null ) ).isEmpty() )
            throw new AssertionError( "Conversation was mistaken for a command" );
        System.out.println( "VoiceAgentCommandTest OK" );
    }

    private static void mediaToggle( final String spoken )
    {
        final java.util.List<String[]> intents = AgentIntent.parse(
            AssistantReplies.voiceCommandText( spoken, "Hornet", null ) );
        if( intents.size() != 1 || !"sys".equals( intents.get( 0 )[ 0 ] )
            || !"playpause".equals( intents.get( 0 )[ 1 ] ) )
            throw new AssertionError( "Unrecognized voice media toggle: " + spoken );
    }

    private static void videoCommand( final String spoken, final String action )
    {
        final java.util.List<String[]> intents = AgentIntent.parse(
            AssistantReplies.voiceCommandText( spoken, "Hornet", null ) );
        if( intents.size() != 1 || !"media".equals( intents.get( 0 )[ 0 ] )
            || !action.equals( intents.get( 0 )[ 1 ] ) )
            throw new AssertionError( "Unrecognized browser video command: " + spoken );
    }
}
