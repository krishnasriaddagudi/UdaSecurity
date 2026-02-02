package com.udacity.catpoint.security;

import com.udacity.catpoint.application.StatusListener;
import com.udacity.catpoint.data.AlarmStatus;
import com.udacity.catpoint.data.ArmingStatus;
import com.udacity.catpoint.data.SecurityRepository;
import com.udacity.catpoint.data.Sensor;
import com.udacity.catpoint.data.SensorType;
import com.udacity.catpoint.images.ImageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class SecurityServiceTest {

    private SecurityRepository repository;
    private ImageService imageService;

    private AtomicReference<AlarmStatus> alarm;
    private AtomicReference<ArmingStatus> arming;
    private Set<Sensor> sensors;

    private SecurityService service;
    private Sensor sensor;

    @BeforeEach
    void setUp() {
        repository = mock(SecurityRepository.class);
        imageService = mock(ImageService.class);

        alarm = new AtomicReference<>(AlarmStatus.NO_ALARM);
        arming = new AtomicReference<>(ArmingStatus.DISARMED);
        sensors = new HashSet<>();

        when(repository.getAlarmStatus()).thenAnswer(inv -> alarm.get());
        doAnswer(inv -> {
            alarm.set(inv.getArgument(0));
            return null;
        }).when(repository).setAlarmStatus(any(AlarmStatus.class));

        when(repository.getArmingStatus()).thenAnswer(inv -> arming.get());
        doAnswer(inv -> {
            arming.set(inv.getArgument(0));
            return null;
        }).when(repository).setArmingStatus(any(ArmingStatus.class));

        when(repository.getSensors()).thenAnswer(inv -> sensors);

        service = new SecurityService(repository, imageService);
        sensor = new Sensor("test sensor", SensorType.DOOR);
        sensors.add(sensor);
    }

    @Test
    void activateSensorWhileArmed_systemGoesToPendingAlarm() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.NO_ALARM);

        service.changeSensorActivationStatus(sensor, true);

        assertEquals(AlarmStatus.PENDING_ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.PENDING_ALARM);
    }

    @Test
    void activateSensorWhenPending_triggersAlarm() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.PENDING_ALARM);

        service.changeSensorActivationStatus(sensor, true);

        assertEquals(AlarmStatus.ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.ALARM);
    }

    // Test multiple sensors triggering alarm
    @Test
    void twoSensorsActivated_secondTriggersAlarm() {
        arming.set(ArmingStatus.ARMED_AWAY);

        Sensor doorSensor = new Sensor("front door", SensorType.DOOR);
        Sensor windowSensor = new Sensor("window", SensorType.WINDOW);
        sensors.add(doorSensor);
        sensors.add(windowSensor);

        service.changeSensorActivationStatus(doorSensor, true);
        assertEquals(AlarmStatus.PENDING_ALARM, alarm.get());

        service.changeSensorActivationStatus(windowSensor, true);
        assertEquals(AlarmStatus.ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.ALARM);
    }

    @Test
    void pendingAlarmWithAllSensorsInactive_resetsToNoAlarm() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.PENDING_ALARM);

        Sensor s1 = new Sensor("sensor1", SensorType.DOOR);
        Sensor s2 = new Sensor("sensor2", SensorType.WINDOW);
        s1.setActive(true);
        s2.setActive(true);
        sensors.clear();
        sensors.add(s1);
        sensors.add(s2);

        service.changeSensorActivationStatus(s1, false);
        assertEquals(AlarmStatus.PENDING_ALARM, alarm.get());

        service.changeSensorActivationStatus(s2, false);
        assertEquals(AlarmStatus.NO_ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.NO_ALARM);
    }

    // alarm already active - sensor changes shouldn't matter
    @Test
    void alarmActive_sensorActivation_noEffect() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.ALARM);

        service.changeSensorActivationStatus(sensor, true);

        assertEquals(AlarmStatus.ALARM, alarm.get());
        verify(repository, never()).setAlarmStatus(AlarmStatus.PENDING_ALARM);
        verify(repository, never()).setAlarmStatus(AlarmStatus.NO_ALARM);
    }

    @Test
    void alarmActive_deactivatingSensor_alarmStaysActive() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.ALARM);
        sensor.setActive(true);

        service.changeSensorActivationStatus(sensor, false);

        assertEquals(AlarmStatus.ALARM, alarm.get());
        verify(repository, never()).setAlarmStatus(AlarmStatus.PENDING_ALARM);
        verify(repository, never()).setAlarmStatus(AlarmStatus.NO_ALARM);
    }

    @Test
    void sensorAlreadyActive_activatedAgainDuringPending_causesAlarm() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.PENDING_ALARM);
        sensor.setActive(true);

        service.changeSensorActivationStatus(sensor, true);

        assertEquals(AlarmStatus.ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.ALARM);
    }

    @Test
    void inactiveSensorDeactivatedAgain_noChange() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.NO_ALARM);
        sensor.setActive(false);

        service.changeSensorActivationStatus(sensor, false);

        assertEquals(AlarmStatus.NO_ALARM, alarm.get());
        verify(repository, never()).setAlarmStatus(any(AlarmStatus.class));
        verify(repository, never()).updateSensor(any(Sensor.class));
    }

    @Test
    void catImageWhileArmedHome_setAlarm() {
        arming.set(ArmingStatus.ARMED_HOME);
        alarm.set(AlarmStatus.NO_ALARM);

        BufferedImage catImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(catImage), any(Float.class))).thenReturn(true);

        service.processImage(catImage);

        assertEquals(AlarmStatus.ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.ALARM);
    }

    // no cat in image
    @Test
    void noCatDetected_noSensorsActive_clearAlarm() {
        arming.set(ArmingStatus.ARMED_HOME);
        alarm.set(AlarmStatus.ALARM);

        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(img), any(Float.class))).thenReturn(false);

        service.processImage(img);

        assertEquals(AlarmStatus.NO_ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.NO_ALARM);
    }

    @Test
    void noCatInImage_butSensorsStillActive_keepAlarm() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.PENDING_ALARM);

        sensor.setActive(true);

        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(img), any(Float.class))).thenReturn(false);

        service.processImage(img);

        assertEquals(AlarmStatus.PENDING_ALARM, alarm.get());
        verify(repository, never()).setAlarmStatus(AlarmStatus.NO_ALARM);
    }

    @Test
    void disarmingSystem_clearsAlarm() {
        alarm.set(AlarmStatus.ALARM);

        service.setArmingStatus(ArmingStatus.DISARMED);

        assertEquals(AlarmStatus.NO_ALARM, alarm.get());
        verify(repository).setArmingStatus(ArmingStatus.DISARMED);
        verify(repository).setAlarmStatus(AlarmStatus.NO_ALARM);
    }

    @Test
    void armingSystem_deactivatesAllSensors() {
        Sensor active = new Sensor("active", SensorType.DOOR);
        Sensor inactive = new Sensor("inactive", SensorType.WINDOW);
        active.setActive(true);
        inactive.setActive(false);
        sensors.clear();
        sensors.add(active);
        sensors.add(inactive);

        service.setArmingStatus(ArmingStatus.ARMED_AWAY);

        assertEquals(false, active.getActive());
        assertEquals(false, inactive.getActive());
        verify(repository).setArmingStatus(ArmingStatus.ARMED_AWAY);
        verify(repository).updateSensor(active);
        verify(repository, never()).updateSensor(inactive);
    }

    @Test
    void armHomeWithCatPresent_triggersAlarm() {
        BufferedImage testImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(testImage), any(Float.class))).thenReturn(true);

        service.processImage(testImage);
        service.setArmingStatus(ArmingStatus.ARMED_HOME);

        assertEquals(AlarmStatus.ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.ALARM);
    }

    @Test
    void addingSensor_callsRepository() {
        StatusListener listener = mock(StatusListener.class);
        service.addStatusListener(listener);

        Sensor newSensor = new Sensor("new sensor", SensorType.DOOR);

        service.addSensor(newSensor);

        verify(repository).addSensor(newSensor);
        verify(listener).sensorStatusChanged();
    }

    @Test
    void testRemoveSensor() {
        StatusListener listener = mock(StatusListener.class);
        service.addStatusListener(listener);

        service.removeSensor(sensor);

        verify(repository).removeSensor(sensor);
        verify(listener).sensorStatusChanged();
    }

    @Test
    void removingStatusListener_stopsNotifications() {
        StatusListener listener = mock(StatusListener.class);
        service.addStatusListener(listener);
        service.removeStatusListener(listener);

        service.setAlarmStatus(AlarmStatus.ALARM);

        verify(listener, never()).notify(any(AlarmStatus.class));
    }

    @Test
    void nullSensor_shouldNotCrash() {
        service.changeSensorActivationStatus(null, true);

        verify(repository, never()).updateSensor(any(Sensor.class));
        verify(repository, never()).setAlarmStatus(any(AlarmStatus.class));
    }

    @Test
    void nullActiveParameter_handledGracefully() {
        service.changeSensorActivationStatus(sensor, null);

        verify(repository, never()).updateSensor(any(Sensor.class));
        verify(repository, never()).setAlarmStatus(any(AlarmStatus.class));
    }

    @Test
    void processingNullImage_shouldntCallImageService() {
        StatusListener listener = mock(StatusListener.class);
        service.addStatusListener(listener);

        service.processImage(null);

        verify(imageService, never()).imageContainsCat(any(BufferedImage.class), any(Float.class));
        verify(listener).catDetected(false);
    }

    @Test
    void catDetectedWhenNotArmedHome_dontTriggerAlarm() {
        arming.set(ArmingStatus.ARMED_AWAY);

        BufferedImage testImg = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(testImg), any(Float.class))).thenReturn(true);

        service.processImage(testImg);

        assertEquals(AlarmStatus.NO_ALARM, alarm.get());
        verify(repository, never()).setAlarmStatus(AlarmStatus.ALARM);
    }

    @Test
    void listenersNotified_whenAlarmChanges() {
        StatusListener listener = mock(StatusListener.class);
        service.addStatusListener(listener);

        arming.set(ArmingStatus.ARMED_AWAY);

        service.changeSensorActivationStatus(sensor, true);

        verify(listener, atLeastOnce()).sensorStatusChanged();
        verify(listener).notify(AlarmStatus.PENDING_ALARM);
    }

    @Test
    void catDetectionNotifiesListeners() {
        StatusListener listener = mock(StatusListener.class);
        service.addStatusListener(listener);

        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(img), any(Float.class))).thenReturn(true);

        service.processImage(img);

        verify(listener).catDetected(true);
    }

    @Test
    void sensorActivatedWhileDisarmed_noAlarmChange() {
        arming.set(ArmingStatus.DISARMED);
        alarm.set(AlarmStatus.NO_ALARM);

        service.changeSensorActivationStatus(sensor, true);

        assertEquals(AlarmStatus.NO_ALARM, alarm.get());
        verify(repository, never()).setAlarmStatus(AlarmStatus.PENDING_ALARM);
        verify(repository, never()).setAlarmStatus(AlarmStatus.ALARM);
    }

    // ========== Additional Tests for Full Coverage ==========

    /**
     * Requirement 1: If alarm is armed and a sensor becomes activated,
     * put the system into pending alarm status.
     */
    @Test
    void requirement1_armedAndSensorActivated_pendingAlarm() {
        arming.set(ArmingStatus.ARMED_HOME);
        alarm.set(AlarmStatus.NO_ALARM);
        sensor.setActive(false);

        service.changeSensorActivationStatus(sensor, true);

        assertEquals(AlarmStatus.PENDING_ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.PENDING_ALARM);
    }

    /**
     * Requirement 2: If alarm is armed and a sensor becomes activated and
     * the system is already pending alarm, set off the alarm.
     */
    @Test
    void requirement2_armedAndSensorActivatedWhilePending_alarm() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.PENDING_ALARM);
        sensor.setActive(false);

        service.changeSensorActivationStatus(sensor, true);

        assertEquals(AlarmStatus.ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.ALARM);
    }

    /**
     * Requirement 3: If pending alarm and all sensors are inactive,
     * return to no alarm state.
     */
    @Test
    void requirement3_pendingAlarmAndAllSensorsInactive_noAlarm() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.PENDING_ALARM);
        sensor.setActive(true);

        service.changeSensorActivationStatus(sensor, false);

        assertEquals(AlarmStatus.NO_ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.NO_ALARM);
    }

    /**
     * Requirement 4: If alarm is active, change in sensor state
     * should not affect the alarm state.
     */
    @Test
    void requirement4_alarmActive_sensorChangeNoEffect() {
        arming.set(ArmingStatus.ARMED_HOME);
        alarm.set(AlarmStatus.ALARM);
        sensor.setActive(false);

        service.changeSensorActivationStatus(sensor, true);

        assertEquals(AlarmStatus.ALARM, alarm.get());
        verify(repository, never()).setAlarmStatus(AlarmStatus.PENDING_ALARM);
        verify(repository, never()).setAlarmStatus(AlarmStatus.NO_ALARM);
    }

    /**
     * Requirement 5: If a sensor is activated while already active and
     * the system is in pending state, change it to alarm state.
     */
    @Test
    void requirement5_sensorActivatedWhileActiveAndPending_alarm() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.PENDING_ALARM);
        sensor.setActive(true);

        service.changeSensorActivationStatus(sensor, true);

        assertEquals(AlarmStatus.ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.ALARM);
    }

    /**
     * Requirement 6: If a sensor is deactivated while already inactive,
     * make no changes to the alarm state.
     */
    @Test
    void requirement6_inactiveSensorDeactivated_noChange() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.NO_ALARM);
        sensor.setActive(false);

        service.changeSensorActivationStatus(sensor, false);

        assertEquals(AlarmStatus.NO_ALARM, alarm.get());
        verify(repository, never()).setAlarmStatus(any(AlarmStatus.class));
    }

    /**
     * Requirement 7: If the camera image contains a cat while the system
     * is armed-home, put the system into alarm status.
     */
    @Test
    void requirement7_catDetectedWhileArmedHome_alarm() {
        arming.set(ArmingStatus.ARMED_HOME);
        alarm.set(AlarmStatus.NO_ALARM);
        BufferedImage catImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(catImage), any(Float.class))).thenReturn(true);

        service.processImage(catImage);

        assertEquals(AlarmStatus.ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.ALARM);
    }

    /**
     * Requirement 8: If the camera image does not contain a cat, change the status
     * to no alarm as long as the sensors are not active.
     */
    @Test
    void requirement8_noCatDetectedAndNoActiveSensors_noAlarm() {
        arming.set(ArmingStatus.ARMED_HOME);
        alarm.set(AlarmStatus.ALARM);
        sensor.setActive(false);
        BufferedImage noCatImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(noCatImage), any(Float.class))).thenReturn(false);

        service.processImage(noCatImage);

        assertEquals(AlarmStatus.NO_ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.NO_ALARM);
    }

    /**
     * Requirement 9: If the system is disarmed, set the status to no alarm.
     */
    @Test
    void requirement9_systemDisarmed_noAlarm() {
        alarm.set(AlarmStatus.PENDING_ALARM);

        service.setArmingStatus(ArmingStatus.DISARMED);

        assertEquals(AlarmStatus.NO_ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.NO_ALARM);
    }

    /**
     * Requirement 10: If the system is armed, reset all sensors to inactive.
     */
    @Test
    void requirement10_systemArmed_allSensorsInactive() {
        sensor.setActive(true);
        Sensor sensor2 = new Sensor("sensor2", SensorType.WINDOW);
        sensor2.setActive(true);
        sensors.add(sensor2);

        service.setArmingStatus(ArmingStatus.ARMED_AWAY);

        assertEquals(false, sensor.getActive());
        assertEquals(false, sensor2.getActive());
        verify(repository).updateSensor(sensor);
        verify(repository).updateSensor(sensor2);
    }

    /**
     * Requirement 11: If the system is armed-home while the camera shows a cat,
     * set the alarm status to alarm.
     */
    @Test
    void requirement11_armedHomeWithCatDetected_alarm() {
        alarm.set(AlarmStatus.NO_ALARM);
        BufferedImage catImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(catImage), any(Float.class))).thenReturn(true);

        service.processImage(catImage);
        service.setArmingStatus(ArmingStatus.ARMED_HOME);

        assertEquals(AlarmStatus.ALARM, alarm.get());
        verify(repository).setAlarmStatus(AlarmStatus.ALARM);
    }

    // ========== Coverage Tests for addSensor, removeSensor, removeStatusListener
    // ==========

    /**
     * Test addSensor updates repository and notifies listeners
     */
    @Test
    void addSensor_updatesRepositoryAndNotifiesListeners() {
        StatusListener listener = mock(StatusListener.class);
        service.addStatusListener(listener);
        Sensor newSensor = new Sensor("new sensor", SensorType.MOTION);

        service.addSensor(newSensor);

        verify(repository).addSensor(newSensor);
        verify(listener).sensorStatusChanged();
    }

    /**
     * Test removeSensor updates repository and notifies listeners
     */
    @Test
    void removeSensor_updatesRepositoryAndNotifiesListeners() {
        StatusListener listener = mock(StatusListener.class);
        service.addStatusListener(listener);

        service.removeSensor(sensor);

        verify(repository).removeSensor(sensor);
        verify(listener).sensorStatusChanged();
    }

    /**
     * Test removeStatusListener stops notifications
     */
    @Test
    void removeStatusListener_stopsNotifications() {
        StatusListener listener = mock(StatusListener.class);
        service.addStatusListener(listener);
        service.removeStatusListener(listener);

        service.setAlarmStatus(AlarmStatus.ALARM);

        verify(listener, never()).notify(any(AlarmStatus.class));
    }

    /**
     * Test getSensors returns empty set when repository returns null
     */
    @Test
    void getSensors_whenRepositoryReturnsNull_returnsEmptySet() {
        when(repository.getSensors()).thenReturn(null);
        SecurityService testService = new SecurityService(repository, imageService);

        Set<Sensor> result = testService.getSensors();

        assertEquals(0, result.size());
    }

    /**
     * Additional branch coverage - sensor already active, no change to state
     */
    @Test
    void sensorAlreadyActive_noStateChange_updatesRepository() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.NO_ALARM);
        sensor.setActive(true);

        service.changeSensorActivationStatus(sensor, true);

        verify(repository).updateSensor(sensor);
    }

    /**
     * Test setAlarmStatus notifies all listeners
     */
    @Test
    void setAlarmStatus_notifiesAllListeners() {
        StatusListener listener1 = mock(StatusListener.class);
        StatusListener listener2 = mock(StatusListener.class);
        service.addStatusListener(listener1);
        service.addStatusListener(listener2);

        service.setAlarmStatus(AlarmStatus.PENDING_ALARM);

        verify(listener1).notify(AlarmStatus.PENDING_ALARM);
        verify(listener2).notify(AlarmStatus.PENDING_ALARM);
    }

    /**
     * Test cat detected notifies listeners
     */
    @Test
    void processImage_catDetected_notifiesListeners() {
        StatusListener listener = mock(StatusListener.class);
        service.addStatusListener(listener);
        BufferedImage catImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(catImage), any(Float.class))).thenReturn(true);

        service.processImage(catImage);

        verify(listener).catDetected(true);
    }

    /**
     * Test no cat detected notifies listeners
     */
    @Test
    void processImage_noCatDetected_notifiesListeners() {
        StatusListener listener = mock(StatusListener.class);
        service.addStatusListener(listener);
        BufferedImage noCatImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(noCatImage), any(Float.class))).thenReturn(false);

        service.processImage(noCatImage);

        verify(listener).catDetected(false);
    }

    /**
     * Test no cat detected but sensors are active - alarm stays active
     */
    @Test
    void processImage_noCatButSensorsActive_alarmStaysActive() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.ALARM);
        sensor.setActive(true);
        BufferedImage noCatImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(noCatImage), any(Float.class))).thenReturn(false);

        service.processImage(noCatImage);

        assertEquals(AlarmStatus.ALARM, alarm.get());
        verify(repository, never()).setAlarmStatus(AlarmStatus.NO_ALARM);
    }

    /**
     * Test cat detected but not armed home - no alarm triggered
     */
    @Test
    void processImage_catDetectedNotArmedHome_noAlarmTriggered() {
        arming.set(ArmingStatus.DISARMED);
        alarm.set(AlarmStatus.NO_ALARM);
        BufferedImage catImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(catImage), any(Float.class))).thenReturn(true);

        service.processImage(catImage);

        assertEquals(AlarmStatus.NO_ALARM, alarm.get());
    }

    /**
     * Test arming to ARMED_AWAY doesn't trigger alarm even with cat
     */
    @Test
    void setArmingStatus_armedAwayWithCat_noAlarm() {
        alarm.set(AlarmStatus.NO_ALARM);
        BufferedImage catImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(catImage), any(Float.class))).thenReturn(true);
        service.processImage(catImage);

        service.setArmingStatus(ArmingStatus.ARMED_AWAY);

        verify(repository).setArmingStatus(ArmingStatus.ARMED_AWAY);
        assertEquals(AlarmStatus.NO_ALARM, alarm.get());
    }

    /**
     * Test sensor deactivated when already inactive and alarm is not pending
     */
    @Test
    void sensorDeactivated_alreadyInactiveAndNoAlarm_noChange() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.NO_ALARM);
        sensor.setActive(false);

        service.changeSensorActivationStatus(sensor, false);

        verify(repository, never()).setAlarmStatus(any(AlarmStatus.class));
        verify(repository, never()).updateSensor(any(Sensor.class));
    }

    /**
     * Test sensor deactivated when pending but other sensors still active
     */
    @Test
    void sensorDeactivated_pendingWithOtherActivesensors_staysPending() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.PENDING_ALARM);

        Sensor sensor1 = new Sensor("sensor1", SensorType.DOOR);
        Sensor sensor2 = new Sensor("sensor2", SensorType.WINDOW);
        sensor1.setActive(true);
        sensor2.setActive(true);
        sensors.clear();
        sensors.add(sensor1);
        sensors.add(sensor2);

        service.changeSensorActivationStatus(sensor1, false);

        assertEquals(AlarmStatus.PENDING_ALARM, alarm.get());
        verify(repository, never()).setAlarmStatus(AlarmStatus.NO_ALARM);
    }

    /**
     * Test sensor activated when system is armed but alarm is already at ALARM
     * This should not change to pending
     */
    @Test
    void sensorActivated_armedButAlarmAlready_noChange() {
        arming.set(ArmingStatus.ARMED_HOME);
        alarm.set(AlarmStatus.ALARM);
        sensor.setActive(false);

        service.changeSensorActivationStatus(sensor, true);

        assertEquals(AlarmStatus.ALARM, alarm.get());
        verify(repository, never()).setAlarmStatus(AlarmStatus.PENDING_ALARM);
    }

    /**
     * Test sensor becomes inactive while ALARM is active - no change
     */
    @Test
    void sensorDeactivated_alarmActive_noChange() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.ALARM);
        sensor.setActive(true);

        service.changeSensorActivationStatus(sensor, false);

        assertEquals(AlarmStatus.ALARM, alarm.get());
        verify(repository, never()).setAlarmStatus(AlarmStatus.NO_ALARM);
    }

    /**
     * Test sensor activated when not armed and not NO_ALARM
     */
    @Test
    void sensorActivated_disarmedButPendingAlarm_staysPending() {
        arming.set(ArmingStatus.DISARMED);
        alarm.set(AlarmStatus.PENDING_ALARM);
        sensor.setActive(false);

        service.changeSensorActivationStatus(sensor, true);

        assertEquals(AlarmStatus.PENDING_ALARM, alarm.get());
        verify(repository, never()).setAlarmStatus(AlarmStatus.ALARM);
    }

    /**
     * Test no cat detected while armed away with sensors active
     */
    @Test
    void noCatDetected_armedAwayWithActiveSensor_noAlarmChange() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.PENDING_ALARM);
        sensor.setActive(true);
        BufferedImage noCatImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(noCatImage), any(Float.class))).thenReturn(false);

        service.processImage(noCatImage);

        assertEquals(AlarmStatus.PENDING_ALARM, alarm.get());
    }

    /**
     * Test cat detected while armed away - should not trigger alarm
     */
    @Test
    void catDetected_armedAwayNotHome_noAlarmTriggered() {
        arming.set(ArmingStatus.ARMED_AWAY);
        alarm.set(AlarmStatus.NO_ALARM);
        sensor.setActive(false);
        BufferedImage catImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        when(imageService.imageContainsCat(eq(catImage), any(Float.class))).thenReturn(true);

        service.processImage(catImage);

        assertEquals(AlarmStatus.NO_ALARM, alarm.get());
        verify(repository, never()).setAlarmStatus(AlarmStatus.ALARM);
    }
}
