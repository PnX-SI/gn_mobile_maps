package fr.geonature.maps.maplibre.layer

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import fr.geonature.maps.maplibre.layer.data.ILayerLocalDataSource
import fr.geonature.maps.maplibre.layer.data.ISelectedLayersLocalDataSource
import fr.geonature.maps.maplibre.layer.data.InMemorySelectedLayersLocalDataSourceImpl
import fr.geonature.maps.maplibre.layer.data.LayerLocalDataSourceImpl
import fr.geonature.maps.maplibre.layer.repository.ILayerRepository
import fr.geonature.maps.maplibre.layer.repository.LayerRepositoryImpl
import javax.inject.Singleton

/**
 * MapLibre layer module.
 *
 * @author S. Grimault
 */
@Module
@InstallIn(SingletonComponent::class)
object MapLibreLayerModule {

    @Singleton
    @Provides
    fun provideLayerLocalDataSource(@ApplicationContext appContext: Context): ILayerLocalDataSource {
        return LayerLocalDataSourceImpl(appContext)
    }

    @Singleton
    @Provides
    fun provideSelectedLayersLocalDataSource(): ISelectedLayersLocalDataSource {
        return InMemorySelectedLayersLocalDataSourceImpl()
    }

    @Singleton
    @Provides
    fun provideLayerRepository(
        localLayerDataSource: ILayerLocalDataSource,
        selectedLayersLocalDataSource: ISelectedLayersLocalDataSource
    ): ILayerRepository {
        return LayerRepositoryImpl(
            localLayerDataSource,
            selectedLayersLocalDataSource
        )
    }
}
