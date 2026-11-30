package com.pixroom.pet;

import com.pixroom.pet.entity.Pet;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class PetStateCalculatorTest {

    private Pet pet(int hunger, int energy, int mood, LocalDateTime lastTick) {
        Pet pet = new Pet();
        pet.setHunger(hunger);
        pet.setEnergy(energy);
        pet.setMood(mood);
        pet.setLastTickAt(lastTick);
        return pet;
    }

    @Test
    void decaysByHourlyRates() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 4, 12, 0);
        Pet pet = pet(20, 80, 70, now.minusHours(2));
        PetStateCalculator.applyDecay(pet, now);
        assertEquals(28, pet.getHunger());
        assertEquals(76, pet.getEnergy());
        assertEquals(68, pet.getMood());
        assertEquals(now, pet.getLastTickAt());
    }

    @Test
    void offlineDecayIsCappedAt24Hours() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 5, 12, 0);
        Pet pet = pet(10, 90, 80, now.minusHours(100));
        PetStateCalculator.applyDecay(pet, now);
        // 24h: hunger +96 -> 100, mood -29 -> 51；精力睡了 7h(+84)、醒着 17h(-34) -> 100
        assertEquals(100, pet.getHunger());
        assertEquals(100, pet.getEnergy());
        assertEquals(51, pet.getMood());
    }

    @Test
    void valuesAreClampedToZeroAndHundred() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 4, 12, 0);
        Pet pet = pet(99, 1, 1, now.minusHours(3));
        PetStateCalculator.applyDecay(pet, now);
        assertEquals(100, pet.getHunger());
        assertEquals(0, pet.getEnergy());
        assertEquals(0, pet.getMood());

        Pet full = pet(0, 100, 100, now.minusHours(3));
        full.setHunger(-99);
        PetStateCalculator.applyDecay(full, now);
        assertEquals(0, full.getHunger());
        assertEquals(94, full.getEnergy());
        assertEquals(96, full.getMood());
    }

    @Test
    void sleepHoursRecoverEnergyAndAwakeHoursDrainIt() {
        Pet slept = pet(20, 10, 70, LocalDateTime.of(2026, 11, 4, 23, 0));
        PetStateCalculator.applyDecay(slept, LocalDateTime.of(2026, 11, 5, 6, 0));
        assertEquals(94, slept.getEnergy());

        Pet awake = pet(20, 40, 70, LocalDateTime.of(2026, 11, 5, 6, 0));
        PetStateCalculator.applyDecay(awake, LocalDateTime.of(2026, 11, 5, 12, 0));
        assertEquals(28, awake.getEnergy());
    }

    @Test
    void restRecoveryAndSleepWindow() {
        assertEquals(50, PetStateCalculator.recoverEnergy(30, 20));
        assertEquals(100, PetStateCalculator.recoverEnergy(95, 20));
        assertTrue(PetStateCalculator.isSleepHour(23));
        assertTrue(PetStateCalculator.isSleepHour(3));
        assertTrue(PetStateCalculator.isSleepHour(0));
        assertFalse(PetStateCalculator.isSleepHour(6));
        assertFalse(PetStateCalculator.isSleepHour(22));
    }

    @Test
    void levelForExpCapsAtTwenty() {
        assertEquals(1, PetStateCalculator.levelForExp(0));
        assertEquals(1, PetStateCalculator.levelForExp(99));
        assertEquals(2, PetStateCalculator.levelForExp(100));
        assertEquals(20, PetStateCalculator.levelForExp(100_000));
    }

    @Test
    void cooldownUsesInclusiveSeconds() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 4, 12, 0, 0);
        assertTrue(PetStateCalculator.isCooling(now.minusSeconds(9), now, 10));
        assertFalse(PetStateCalculator.isCooling(now.minusSeconds(10), now, 10));
        assertNull(PetStateCalculator.cooldownUntil(null, 30));
        assertEquals(now.plusSeconds(30), PetStateCalculator.cooldownUntil(now, 30));
    }
}