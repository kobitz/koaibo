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
        JMenu library = new JMenu("Saved Inventions");
        menu.add(library);
        library.addMenuListener(new javax.swing.event.MenuListener() {
            private int generation;
            public void menuCanceled(javax.swing.event.MenuEvent e) { generation++; }
            public void menuDeselected(javax.swing.event.MenuEvent e) { generation++; }
            public void menuSelected(javax.swing.event.MenuEvent e) {
                int request = ++generation;
                var set = m.getImageSet();
                var config = m.getConfiguration();
                library.removeAll();
                library.add("Loading…").setEnabled(false);
                java.util.concurrent.CompletableFuture.supplyAsync(() -> Inventor.kept(set, config))
                    .whenCompleteAsync((recipes, error) -> {
                        if (generation != request || m.isDisposed()) return;
                        library.removeAll();
                        if (error != null || recipes.isEmpty()) {
                            library.add(error == null ? "No saved inventions" : "Could not load inventions").setEnabled(false);
                        } else {
                            int index = 0;
                            JMenu page = library;
                            for (var entry : recipes.entrySet()) {
                                if (recipes.size() > 20 && index % 20 == 0) {
                                    page = new JMenu((index + 1) + "–" + Math.min(index + 20, recipes.size()));
                                    library.add(page);
                                }
                                page.add(entry.getKey()).addActionListener(click -> {
                                    if (set.equals(m.getImageSet())) Inventor.play(m, entry.getValue());
                                });
                                index++;
                            }
                        }
                        library.getPopupMenu().pack();
                    }, javax.swing.SwingUtilities::invokeLater);
            }
        });
        return menu;
    }
}
