package sms.service;

import sms.TestDb;

class AuthServiceTest extends AuthRules {
    @Override
    protected TestDb.Engine engine() {
        return TestDb.Engine.H2;
    }
}
