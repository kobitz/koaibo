package com.group_finity.mascot;

import java.awt.image.BufferedImage;

public class StatusBookTest
{
    public static void main(String[] args)
    {
        var book = BattleData.status();
        var burn = book.get("burn");
        assert burn.damage() == 6 && burn.interval() == 6 && burn.statPercent("atk") == 50 && burn.statPercent("def") == 100 && burn.color() == 0xE8502A;
        assert book.get("paralysis").fail() == 25 && book.get("paralysis").statPercent("speed") == 50 && book.get("poison").damage() == 12;
        assert book.get("freeze").thaw() == 20 && book.get("sleep").seconds() == 4 && book.get("confusion").selfHit() == 33
            && book.get("confusion").power() == 40 && book.get("flinch").nanos() == 1_500_000_000L && book.get("protect").seconds() == 6;

        // An edit changes the numbers and bad lines are ignored; a missing file keeps the built-in defaults.
        var edited = StatusBook.parse("Burn | damage: 10 | interval: 3 | stat: atk 25%, spdef 80% | color: #112233\nPoison | damage: oops\nNonsense | damage: 5\n");
        assert edited.get("burn").damage() == 10 && edited.get("burn").intervalNanos() == 3_000_000_000L && edited.get("burn").statPercent("atk") == 25
            && edited.get("burn").statPercent("spdef") == 80 && edited.get("burn").color() == 0x112233;
        assert edited.get("poison").damage() == 12 : "an unreadable value keeps the default";
        assert StatusBook.parse("").get("burn").damage() == 6 && StatusBook.parse("").get("paralysis").fail() == 25;

        // The rules reach BattleStatus.
        assert BattleStatus.rule("burn").damage() == burn.damage() && BattleStatus.confusionPower() == 40;

        // Every status square has an icon file.
        for (String kind : new String[] { "burn", "paralysis", "poison", "freeze", "sleep" })
        {
            BufferedImage icon = BattleData.icon(book.get(kind).icon());
            assert icon != null && icon.getWidth() == 22 && icon.getHeight() == 22 : kind;
            boolean any = false;
            for (int y = 0; y < 22 && !any; y++) for (int x = 0; x < 22 && !any; x++) any = (icon.getRGB(x, y) >>> 24) != 0;
            assert any : kind + " icon is empty";
        }
        assert BattleData.icon("nothing.png") == null && BattleData.icon("") == null;
        System.out.println("StatusBookTest OK");
    }
}
