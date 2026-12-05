package ctu.project.duricare.telemetry.iotlab.service;

import java.util.concurrent.locks.ReentrantLock;

import org.springframework.stereotype.Component;

/**
 * Shared by manual/scheduled runs and mapping writes, within this JVM only.
 */
@Component
public class IotLabExecutionGate {
    private final ReentrantLock lock = new ReentrantLock();

    public boolean enter() {
        return lock.tryLock();
    }

    public void leave() {
        lock.unlock();
    }
}
