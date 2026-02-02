package com.udacity.catpoint.security;

import com.udacity.catpoint.application.StatusListener;
import com.udacity.catpoint.data.AlarmStatus;
import com.udacity.catpoint.data.ArmingStatus;
import com.udacity.catpoint.data.SecurityRepository;
import com.udacity.catpoint.data.Sensor;
import com.udacity.catpoint.images.ImageService;

import java.awt.image.BufferedImage;
import java.util.HashSet;
import java.util.Set;

/**
 * Core business rules for the CatPoint security application.
 */
public class SecurityService {

    private static final float CAT_CONFIDENCE = 50.0f;

    private final SecurityRepository securityRepository;
    private final ImageService imageService;
    private final Set<StatusListener> statusListeners = new HashSet<>();

    private boolean catRecentlySeen;

    public SecurityService(SecurityRepository securityRepository, ImageService imageService) {
        this.securityRepository = securityRepository;
        this.imageService = imageService;
    }

    public void addStatusListener(StatusListener statusListener) {
        statusListeners.add(statusListener);
    }

    public void removeStatusListener(StatusListener statusListener) {
        statusListeners.remove(statusListener);
    }

    public void setAlarmStatus(AlarmStatus status) {
        securityRepository.setAlarmStatus(status);
        statusListeners.forEach(listener -> listener.notify(status));
    }

    public void setArmingStatus(ArmingStatus newStatus) {
        securityRepository.setArmingStatus(newStatus);

        if (newStatus == ArmingStatus.DISARMED) {
            setAlarmStatus(AlarmStatus.NO_ALARM);
            return;
        }

        getSensors().forEach(sensor -> {
            if (sensor.getActive()) {
                sensor.setActive(false);
                securityRepository.updateSensor(sensor);
            }
        });
        notifySensorListeners();

        if (newStatus == ArmingStatus.ARMED_HOME && catRecentlySeen) {
            setAlarmStatus(AlarmStatus.ALARM);
        }
    }

    public void changeSensorActivationStatus(Sensor sensor, Boolean active) {
        if (sensor == null || active == null) {
            return;
        }

        AlarmStatus currentAlarm = getAlarmStatus();
        boolean wasActive = sensor.getActive();

        if (!wasActive && !active) {
            return;
        }

        if (currentAlarm == AlarmStatus.ALARM) {
            sensor.setActive(active);
            securityRepository.updateSensor(sensor);
            notifySensorListeners();
            return;
        }

        if (wasActive && active && currentAlarm == AlarmStatus.PENDING_ALARM) {
            setAlarmStatus(AlarmStatus.ALARM);
        }

        sensor.setActive(active);
        securityRepository.updateSensor(sensor);

        if (!wasActive && active) {
            handleSensorActivated();
        } else if (wasActive && !active) {
            handleSensorDeactivated();
        }

        notifySensorListeners();
    }

    private void handleSensorActivated() {
        if (getArmingStatus() == ArmingStatus.DISARMED) {
            return;
        }

        AlarmStatus currentStatus = getAlarmStatus();
        if (currentStatus == AlarmStatus.NO_ALARM) {
            setAlarmStatus(AlarmStatus.PENDING_ALARM);
        } else if (currentStatus == AlarmStatus.PENDING_ALARM) {
            setAlarmStatus(AlarmStatus.ALARM);
        }
    }

    private void handleSensorDeactivated() {
        if (getAlarmStatus() == AlarmStatus.PENDING_ALARM && !hasAnyActiveSensor()) {
            setAlarmStatus(AlarmStatus.NO_ALARM);
        }
    }

    public void processImage(BufferedImage currentCameraImage) {
        boolean catDetected = currentCameraImage != null
                && imageService.imageContainsCat(currentCameraImage, CAT_CONFIDENCE);
        updateCatState(catDetected);
    }

    private void updateCatState(boolean catDetected) {
        this.catRecentlySeen = catDetected;
        if (catDetected && getArmingStatus() == ArmingStatus.ARMED_HOME) {
            setAlarmStatus(AlarmStatus.ALARM);
        } else if (!catDetected && !hasAnyActiveSensor()) {
            setAlarmStatus(AlarmStatus.NO_ALARM);
        }
        statusListeners.forEach(listener -> listener.catDetected(catDetected));
    }

    private boolean hasAnyActiveSensor() {
        Set<Sensor> sensors = securityRepository.getSensors();
        return sensors != null && sensors.stream().anyMatch(Sensor::getActive);
    }

    private void notifySensorListeners() {
        statusListeners.forEach(StatusListener::sensorStatusChanged);
    }

    public AlarmStatus getAlarmStatus() {
        return securityRepository.getAlarmStatus();
    }

    public Set<Sensor> getSensors() {
        Set<Sensor> sensors = securityRepository.getSensors();
        return sensors == null ? Set.of() : sensors;
    }

    public void addSensor(Sensor sensor) {
        securityRepository.addSensor(sensor);
        notifySensorListeners();
    }

    public void removeSensor(Sensor sensor) {
        securityRepository.removeSensor(sensor);
        notifySensorListeners();
    }

    public ArmingStatus getArmingStatus() {
        return securityRepository.getArmingStatus();
    }
}
