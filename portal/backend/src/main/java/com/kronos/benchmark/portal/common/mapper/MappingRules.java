package com.kronos.benchmark.portal.common.mapper;

import org.mapstruct.InjectionStrategy;
import org.mapstruct.MapperConfig;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.control.MappingControl;

/**
 * The rules of every mapper: a target without a source and a conversion that nobody wrote down are compile errors. Mappers
 * only translate. Who may see something is decided in the services, before a mapper is asked.
 */
@MapperConfig(
        componentModel = MappingConstants.ComponentModel.SPRING,
        injectionStrategy = InjectionStrategy.CONSTRUCTOR,
        unmappedTargetPolicy = ReportingPolicy.ERROR,
        typeConversionPolicy = ReportingPolicy.ERROR,
        mappingControl = MappingRules.OnlyWrittenConversions.class)
public interface MappingRules {

    @MappingControl(MappingControl.Use.DIRECT)
    @MappingControl(MappingControl.Use.MAPPING_METHOD)
    @interface OnlyWrittenConversions {
    }
}
