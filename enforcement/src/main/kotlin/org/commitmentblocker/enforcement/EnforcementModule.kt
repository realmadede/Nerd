package org.commitmentblocker.enforcement

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class EnforcementModule {

    @Binds
    @Singleton
    abstract fun bindPackagePolicyController(impl: DeviceOwnerController): PackagePolicyController
}
