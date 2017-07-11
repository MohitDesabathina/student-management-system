package sms.service;

import sms.TestDb;

class ConcurrencyTest extends Concurrency {
    @Override
    protected TestDb.Engine engine() {
        return TestDb.Engine.H2;
    }
}
