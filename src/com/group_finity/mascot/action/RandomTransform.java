package com.group_finity.mascot.action;

import java.util.List;
import java.util.ResourceBundle;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;

import com.group_finity.mascot.Main;
import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.VariableMap;

/** A normal transform that loads another installed form and keeps the source face. */
public final class RandomTransform extends Transform
{
    private static final java.util.concurrent.Executor LOADER = Executors.newSingleThreadExecutor(task ->
    {
        Thread thread = new Thread(task, "MascotTransformLoader");
        thread.setDaemon(true);
        return thread;
    });

    private CompletableFuture<String> destination;

    public RandomTransform(ResourceBundle schema, List<Animation> animations, VariableMap variables)
    {
        super(schema, animations, variables);
    }

    @Override public void init(Mascot mascot) throws VariableException
    {
        super.init(mascot);
        Object selection = mascot.getUserData("TransformRequestedForm");
        mascot.setUserData("TransformRequestedForm", null);
        if (!isTransformationEnabled()) return;
        String source = mascot.getImageSet();
        String requested = selection instanceof String name ? name : null;
        destination = CompletableFuture.supplyAsync(() -> Main.getInstance().loadTransformForm(source, requested), LOADER);
    }

    @Override public boolean hasNext() throws VariableException
    {
        return super.hasNext() || (destination != null && getTime() < 750);
    }

    @Override protected void tick() throws LostGroundException, VariableException
    {
        if (getTime() < getAnimation().getDuration()) super.tick();
        else if (isTransformationEnabled()) transform();
        else destination = null;
    }

    @Override protected void transform()
    {
        if (destination == null || !destination.isDone()) return;
        String form = destination.isCompletedExceptionally() ? null : destination.getNow(null);
        destination = null;
        if (form == null || Main.getInstance().getConfiguration(form) == null) return;
        Mascot mascot = getMascot();
        mascot.rememberTransformOrigin();
        applyForm(mascot, form, "");
    }
}
