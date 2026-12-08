package dev.novacain.arc.sidekey;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import dev.novacain.arc.sidekey.logic.SideKeyGesture;

import static dev.novacain.arc.sidekey.logic.SideKeyGesture.Gesture.*;
import static org.junit.Assert.*;

public class SideKeyGestureTest {
    private final List<SideKeyGesture.Gesture> actions = new ArrayList<>();
    private final SideKeyGesture gesture = new SideKeyGesture(300, 500, actions::add);

    @Test public void singleWaitsForTheDoubleTapWindow() {
        gesture.down(0); gesture.up(50, false);
        gesture.advance(349); assertTrue(actions.isEmpty());
        gesture.advance(350); assertEquals(List.of(SINGLE), actions);
        gesture.advance(1000); assertEquals(1, actions.size());
    }

    @Test public void doubleDoesNotAlsoProduceSingles() {
        gesture.down(0); gesture.up(50, false);
        gesture.down(200); gesture.up(250, false);
        gesture.advance(2000); assertEquals(List.of(DOUBLE), actions);
    }

    @Test public void holdFiresOnceAndReleaseDoesNotClick() {
        gesture.down(0); gesture.advance(499); assertTrue(actions.isEmpty());
        gesture.advance(500); gesture.advance(2000);
        gesture.up(2100, false); gesture.advance(3000);
        assertEquals(List.of(HOLD), actions);
    }

    @Test public void repeatedDownDoesNotResetTheHoldTimer() {
        gesture.down(0); gesture.down(100); gesture.down(400);
        gesture.advance(500); assertEquals(List.of(HOLD), actions);
    }

    @Test public void cancelDiscardsPendingSingle() {
        gesture.down(0); gesture.up(30, false); gesture.cancel();
        gesture.advance(1000); assertTrue(actions.isEmpty()); assertTrue(gesture.idle());
    }

    @Test public void cancelDiscardsPendingHold() {
        gesture.down(0); gesture.cancel(); gesture.advance(1000);
        assertTrue(actions.isEmpty()); assertEquals(-1, gesture.deadline());
    }

    @Test public void canceledReleaseDoesNotCreateAnOverdueHold() {
        gesture.down(0); gesture.up(800, true); gesture.advance(2000);
        assertTrue(actions.isEmpty());
    }

    @Test public void aSecondPressAfterTheWindowIsANewSingle() {
        gesture.down(0); gesture.up(30, false);
        gesture.down(400); gesture.up(450, false); gesture.advance(900);
        assertEquals(List.of(SINGLE, SINGLE), actions);
    }

    @Test public void aPressAtTheBoundaryDoesNotStealThePreviousSingle() {
        gesture.down(0); gesture.up(30, false);
        gesture.down(330); gesture.up(360, false); gesture.advance(660);
        assertEquals(List.of(SINGLE, SINGLE), actions);
    }

    @Test public void triplePressIsADoubleThenASingle() {
        gesture.down(0); gesture.up(20, false);
        gesture.down(80); gesture.up(100, false);
        gesture.down(180); gesture.up(200, false); gesture.advance(500);
        assertEquals(List.of(DOUBLE, SINGLE), actions);
    }

    @Test public void configuredTriplePressDoesNotAlsoFireDouble() {
        gesture.combinations(true, false);
        gesture.down(0); gesture.up(20, false);
        gesture.down(80); gesture.up(100, false);
        assertTrue(actions.isEmpty());
        assertEquals(500, gesture.deadline());
        gesture.down(450); gesture.up(470, false);
        gesture.advance(1000);
        assertEquals(List.of(TRIPLE), actions);
    }

    @Test public void doubleFiresAfterThirdTapWindowOnlyWithTripleEnabled() {
        gesture.combinations(true, false);
        gesture.down(0); gesture.up(20, false);
        gesture.down(80); gesture.up(100, false);
        gesture.advance(499); assertTrue(actions.isEmpty());
        gesture.advance(500); assertEquals(List.of(DOUBLE), actions);
    }

    @Test public void configuredTapHoldFiresInsteadOfDoubleOrHold() {
        gesture.combinations(false, true);
        gesture.down(0); gesture.up(20, false);
        gesture.down(365); gesture.advance(864); assertTrue(actions.isEmpty());
        gesture.advance(865); gesture.up(950, false); gesture.advance(2000);
        assertEquals(List.of(TAP_HOLD), actions);
    }

    @Test public void cancelledThirdPressCannotFireADelayedDouble() {
        gesture.combinations(true, true);
        gesture.down(0); gesture.up(20, false);
        gesture.down(80); gesture.up(100, false);
        gesture.down(180); gesture.up(200, true); gesture.advance(1000);
        assertTrue(actions.isEmpty());
        assertTrue(gesture.idle());
    }

    @Test public void holdingTheSecondPressOnlyProducesHold() {
        gesture.down(0); gesture.up(20, false);
        gesture.down(80); gesture.advance(580); gesture.up(650, false); gesture.advance(2000);
        assertEquals(List.of(HOLD), actions);
    }

    @Test public void unmatchedReleaseDoesNothing() {
        gesture.up(100, false); gesture.advance(1000);
        assertTrue(actions.isEmpty()); assertTrue(gesture.idle());
    }

    @Test public void deadlineTracksHoldThenSingleThenIdle() {
        gesture.down(100); assertEquals(600, gesture.deadline());
        gesture.up(150, false); assertEquals(450, gesture.deadline());
        gesture.advance(450); assertEquals(-1, gesture.deadline()); assertTrue(gesture.idle());
    }

    @Test public void cancellationAllowsTheNextGestureToStartCleanly() {
        gesture.down(0); gesture.up(30, false); gesture.cancel();
        gesture.down(100); gesture.up(150, false); gesture.advance(450);
        assertEquals(List.of(SINGLE), actions);
    }
}
