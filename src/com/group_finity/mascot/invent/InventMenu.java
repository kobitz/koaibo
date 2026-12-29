package com.group_finity.mascot.invent;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.assistant.AssistantShared;
import com.group_finity.mascot.assistant.AssistantSupport;
import javax.swing.JMenu;
import javax.swing.JMenuItem;

/** Right-click entries for a mascot's inventions. */
public final class InventMenu
{
    private InventMenu() { }

    public static JMenu build( final Mascot m )
    {
        final JMenu menu = new JMenu( "Inventions" );
        final JMenuItem invent = new JMenuItem( "Invent Something" );
        invent.setEnabled( AssistantShared.aiEnabled() );
        invent.addActionListener( e ->
        {
            if( AssistantShared.ollamaClient == null ) AssistantShared.ollamaClient = AssistantSupport.createOllamaClient();
            Inventor.invent( m, AssistantShared.ollamaClient, null, false, name -> { } );
        } );
        menu.add( invent );
        final JMenuItem look = new JMenuItem( "Look Closely" );
        look.addActionListener( e -> Inventor.lookClosely( m ) );
        menu.add( look );
        final Recipe last = Inventor.last( m.getId() );
        final JMenuItem keep = new JMenuItem( last == null ? "Keep Last Invention" : "Keep \"" + last.name() + "\"" );
        keep.setEnabled( last != null );
        keep.addActionListener( e -> Inventor.keep( m ) );
        menu.add( keep );
        final var kept = Inventor.kept( m.getImageSet(), m.getConfiguration() );
        if( !kept.isEmpty() ) menu.addSeparator();
        kept.forEach( ( name, recipe ) ->
        {
            final JMenuItem item = new JMenuItem( name );
            item.addActionListener( e -> Inventor.play( m, recipe ) );
            menu.add( item );
        } );
        return menu;
    }
}
