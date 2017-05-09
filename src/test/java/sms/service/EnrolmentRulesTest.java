package sms.service;

import sms.TestDb;

class EnrolmentRulesTest extends EnrolmentRules {
    @Override
    protected TestDb.Engine engine() {
        return TestDb.Engine.H2;
    }
}
