package io.github.chaosz.harmonysystemui.core;

import java.util.List;
import static io.github.chaosz.harmonysystemui.core.StatusRules.*;

/** Synthetic input only. IDs are stable across preview, replay and configuration changes. */
public enum Samples {
    NORMAL, SWAP, ROAM, LOW, SAVE, CHARGING, NO_SIM, PLANE, CAPSULE, LOCKED, IMMERSIVE;

    public Content status(float measuredClock, float measuredOperator) {
        Sim primary = new Sim(5, Radio.G5, false, Flow.BOTH, false);
        Sim second = new Sim(3, Radio.G4P, false, Flow.NONE, false);
        Signal dual = new Signal(primary, second, false, false, false);
        Wifi wifi = new Wifi(4, 7, true, Flow.IN, false, false);
        Battery regular = new Battery(86, Charge.NONE, false, Label.INSIDE);
        return switch (this) {
            case NORMAL -> new Content(measuredClock, 0, 0, 2, false, List.of(Mark.PAIRED), dual, wifi, regular);
            case SWAP -> new Content(measuredClock, 0, 0, 9, false, List.of(Mark.PAIRED, Mark.HD),
                    new Signal(new Sim(3, Radio.G4P, false, Flow.IN, false),
                            new Sim(5, Radio.G5, false, Flow.NONE, false), false, false, true), null,
                    new Battery(99, Charge.NONE, false, Label.INSIDE));
            case ROAM -> new Content(measuredClock, measuredOperator, 0, 3, false, List.of(Mark.VPN),
                    new Signal(new Sim(2, Radio.HP, true, Flow.OUT, false), null, false, false, false),
                    new Wifi(1, 6, false, Flow.NONE, true, false), regular);
            case LOW -> new Content(measuredClock, 0, 0, 1, false, List.of(Mark.MUTE, Mark.LOCATION),
                    new Signal(new Sim(0, Radio.UNKNOWN, false, Flow.NONE, false), null, false, false, false),
                    null, new Battery(9, Charge.NONE, false, Label.INSIDE));
            case SAVE -> new Content(measuredClock, 0, 0, 0, false, List.of(Mark.BLUETOOTH), dual,
                    new Wifi(2, 6, true, Flow.IDLE, false, false),
                    new Battery(10, Charge.NONE, true, Label.INSIDE));
            case CHARGING -> new Content(measuredClock, 0, 0, 1, false, List.of(Mark.HEADSET), dual,
                    new Wifi(3, 0, false, Flow.IN, false, false),
                    new Battery(100, Charge.SUPER, true, Label.INSIDE));
            case NO_SIM -> new Content(measuredClock, 0, 0, 0, false, List.of(Mark.ALARM),
                    new Signal(null, null, true, false, false), null,
                    new Battery(20, Charge.NONE, false, Label.BESIDE));
            case PLANE -> new Content(measuredClock, 0, 0, 0, false, List.of(Mark.MUTE),
                    new Signal(null, null, false, true, false), wifi,
                    new Battery(70, Charge.NORMAL, false, Label.OFF));
            case CAPSULE -> new Content(measuredClock, 0, 58, 3, true, List.of(Mark.PAIRED),
                    new Signal(primary, second, false, false, true), wifi, regular);
            case LOCKED -> new Content(0, measuredOperator, 0, 0, true, List.of(Mark.NFC, Mark.LOCATION),
                    dual, wifi, regular);
            case IMMERSIVE -> new Content(measuredClock, 0, 0, 3, true, List.of(Mark.PAIRED), dual, wifi, regular);
        };
    }
}
