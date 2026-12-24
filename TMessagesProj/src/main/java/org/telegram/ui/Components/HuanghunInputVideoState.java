package org.telegram.ui.Components;

/** Ownership gate for the library preview; the recording UI remains owned by EnterView. */
final class HuanghunInputVideoState {
    private enum Phase { IDLE, PREPARING, RECORDING }
    private Phase phase = Phase.IDLE;

    boolean beginPreview() {
        if (phase != Phase.IDLE) {
            return false;
        }
        phase = Phase.PREPARING;
        return true;
    }

    boolean confirm() {
        if (phase != Phase.PREPARING) {
            return false;
        }
        phase = Phase.RECORDING;
        return true;
    }

    boolean isPreparing() {
        return phase == Phase.PREPARING;
    }

    boolean isRecording() {
        return phase == Phase.RECORDING;
    }

    boolean finish() {
        if (phase == Phase.IDLE) {
            return false;
        }
        phase = Phase.IDLE;
        return true;
    }
}
