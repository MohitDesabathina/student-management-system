package sms.service;

import sms.TestDb;

class AuditTest extends Audit {
    @Override
    protected TestDb.Engine engine() {
        return TestDb.Engine.H2;
    }
}
