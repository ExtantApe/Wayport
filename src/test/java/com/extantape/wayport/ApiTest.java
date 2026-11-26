package com.extantape.wayport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.extantape.wayport.api.WayportApi;
import com.extantape.wayport.api.WayportApi.Access;
import com.extantape.wayport.api.WayportApi.SendResult;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

class ApiTest {
    @Test
    void onlyAPlayerHoldingThePermissionOnASetUpServerIsAllowed() {
        assertEquals(Access.ALLOWED, Api.decide(true, true));
        assertEquals(Access.NO_PERMISSION, Api.decide(true, false));
        assertEquals(Access.NOT_SET_UP, Api.decide(false, true));
        assertEquals(Access.NOT_SET_UP, Api.decide(false, false));
    }

    @Test
    void theApiOffersNoWayToActWithoutNamingThePlayer() {
        // Every call that decides or does something takes the player it is about, and nothing takes a flag, a
        // permission name or a sender that could stand in for the player's own rights.
        for (Method m : WayportApi.class.getDeclaredMethods()) {
            if (m.getName().equals("apiVersion")) continue;
            assertEquals(List.of(Player.class), Arrays.asList(m.getParameterTypes()), m.getName());
        }
    }

    @Test
    void versionOneHasTheMethodsCallersFindByName() throws NoSuchMethodException {
        assertEquals(1, WayportApi.VERSION);
        assertEquals(1, new Api(null, null).apiVersion());
        assertEquals(int.class, WayportApi.class.getMethod("apiVersion").getReturnType());
        assertEquals(boolean.class, WayportApi.class.getMethod("mayUse", Player.class).getReturnType());
        assertEquals(Access.class, WayportApi.class.getMethod("access", Player.class).getReturnType());
        assertEquals(SendResult.class, WayportApi.class.getMethod("send", Player.class).getReturnType());
        assertTrue(Modifier.isPublic(WayportApi.class.getModifiers()));
    }

    @Test
    void theImplementationStaysInternal() {
        assertFalse(Modifier.isPublic(Api.class.getModifiers()));
    }

    @Test
    void onlyStartedMeansACountdownBegan() {
        // A caller that treats anything else as a refusal stays right when values are added: keep these names.
        assertEquals(List.of("STARTED", "ALREADY_COUNTING", "NO_PERMISSION", "NOT_SET_UP", "CLOSED"), Arrays.stream(SendResult.values()).map(Enum::name).toList());
        assertEquals(List.of("ALLOWED", "NO_PERMISSION", "NOT_SET_UP"), Arrays.stream(Access.values()).map(Enum::name).toList());
    }
}
