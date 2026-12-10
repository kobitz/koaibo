package com.group_finity.mascot;

import java.util.List;

public class FieldAbilitiesTest
{
    private static final long S = 1_000_000_000L;

    private static BattleMath.Move move(String name, int power, String type, int accuracy, boolean special, String effects)
    {
        return new BattleMath.Move(power, type, accuracy, special, MoveEffect.parse(effects), false);
    }

    public static void main(String[] args)
    {
        var abilities = BattleData.abilities();
        assert abilities.fieldSet("Drizzle").equals("rain") && abilities.fieldSet("Electric Surge").equals("electricterrain");
        assert abilities.fieldSetSeconds("Drought") == 60 && abilities.fieldSet("Levitate").isEmpty() && abilities.fieldSet("nonsense").isEmpty();
        assert abilities.fieldSpeed("Swift Swim", List.of("rain")) == 2 && abilities.fieldSpeed("Swift Swim", List.of("sun")) == 1
            && abilities.fieldSpeed("Swift Swim", List.of()) == 1 && abilities.fieldSpeed("Chlorophyll", List.of("sun", "grassyterrain")) == 2;
        assert abilities.fieldHeal("Rain Dish", List.of("rain")) == 6 && abilities.fieldHeal("Rain Dish", List.of("snow")) == 0;
        assert abilities.fieldImmune("Overcoat", "sandstorm") && !abilities.fieldImmune("Overcoat", "rain");
        assert abilities.fieldCures("Hydration", List.of("rain")) && !abilities.fieldCures("Hydration", List.of("sun"));
        assert abilities.fieldEvasion("Sand Veil", List.of("sandstorm")) == 0.8 && abilities.fieldEvasion("Sand Veil", List.of("snow")) == 1;
        assert abilities.fieldPower("Solar Power", List.of("sun"), "Fire", true) == 1.5 && abilities.fieldPower("Solar Power", List.of("sun"), "Fire", false) == 1;
        assert abilities.fieldPower("Sand Force", List.of("sandstorm"), "Rock", false) == 1.3 && abilities.fieldPower("Sand Force", List.of("sandstorm"), "Fire", false) == 1;
        assert abilities.resist("Dry Skin", "Water") == 0.5;

        BattleField field = new BattleField(BattleData.field());

        // Chip with immunity.
        field.set("sandstorm", 0);
        assert field.chipPercent("Fire", "", S, key -> false) == 6 && field.chipPercent("Fire", "", S, key -> key.equals("sandstorm")) == 0;
        assert field.keys(S).equals(List.of("sandstorm"));

        // Weather Ball and Terrain Pulse take the field's type and double.
        var ball = move("Weather Ball", 50, "Normal", 100, true, "weatherball");
        assert field.adjust(ball, S).type().equals("Rock") && field.adjust(ball, S).power() == 100;
        field.clear();
        assert field.adjust(ball, 0) == ball : "no weather leaves it alone";
        field.set("rain", 0);
        assert field.adjust(ball, S).type().equals("Water");
        field.set("grassyterrain", 0);
        var pulse = move("Terrain Pulse", 50, "Normal", 100, true, "terrainpulse");
        assert field.adjust(pulse, S).type().equals("Grass") && field.adjust(pulse, S).power() == 100;
        assert field.adjust(ball, S).type().equals("Water") : "weather ball ignores terrain";

        // Thunder, Blizzard, Solar Beam.
        var thunder = move("Thunder", 110, "Electric", 70, true, "paralysis:30/faccrain+100/faccsun+50");
        assert field.adjust(thunder, S).accuracy() == 100 && field.adjust(thunder, S).effects().size() == 3;
        field.set("sun", 0);
        assert field.adjust(thunder, S).accuracy() == 50;
        var solar = move("Solar Beam", 120, "Grass", 100, true, "fpowerrain-50/fpowersandstorm-50/fpowersnow-50");
        assert field.adjust(solar, S).power() == 120;
        field.set("rain", 0);
        assert field.adjust(solar, S).power() == 60;
        assert field.adjust(solar, 40 * S).power() == 120 : "expired rain no longer halves it";

        // Moonlight style healing depends on the weather.
        var moonlight = MoveEffect.parse("self.heal+50/fhealsun+67/fhealrain+25");
        field.clear();
        assert field.healFor(moonlight, 50, 0) == 50;
        field.set("sun", 0);
        assert field.healFor(moonlight, 50, S) == 67;
        field.set("rain", 0);
        assert field.healFor(moonlight, 50, S) == 25;

        // Effects parse and are rules, not statuses.
        assert MoveEffect.parse("fpowerrain-50").get(0).isDamageRule() && MoveEffect.parse("weatherball").get(0).isFieldRule();
        assert !MoveEffect.valid("fpowerhurricane+50") && !MoveEffect.valid("faccrain+0") && !MoveEffect.valid("self.weatherball");
        assert MoveEffect.parse("fpowerrain-50").get(0).describe().equals("Power -50% in Rain");

        // Damage uses the holder's field power.
        var attacker = new BattleMath.Stats(100, 100, "Normal", 100, 100, 50, "", "Solar Power");
        var plain = new BattleMath.Stats(100, 100, "Normal", 100, 100, 50, "", "");
        var target = new BattleMath.Stats(100, 100, "Normal");
        var fire = new BattleMath.Move(80, "Fire", 100, true);
        BattleField.SHARED.clear();
        int base = BattleMath.damage(attacker, target, fire, 0, 0.5);
        BattleField.SHARED.set("sun", System.nanoTime());
        int sunny = BattleMath.damage(attacker, target, fire, 0, 0.5);
        int control = BattleMath.damage(plain, target, fire, 0, 0.5);
        BattleField.SHARED.clear();
        assert sunny > control && control > base : base + " " + control + " " + sunny;

        System.out.println("FieldAbilitiesTest OK");
    }
}
