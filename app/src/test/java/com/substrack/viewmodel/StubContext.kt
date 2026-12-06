package com.substrack.viewmodel

/**
 * No-op android.content.Context for JVM unit tests: subclasses
 * `android.content.ContextWrapper` (a non-abstract class in the stub android.jar),
 * passing null as the base. The ViewModel only stores the context and never calls it
 * in the code paths under test (getSubscriptionsNeedingNotification only reads the DAO
 * and the clock), so no Context method is ever invoked at test time.
 */
class StubContext : android.content.ContextWrapper(null)
