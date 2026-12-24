package com.kronos.benchmark.mock.common.mapper;

import org.mapstruct.InjectionStrategy;
import org.mapstruct.MapperConfig;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.control.MappingControl;

/** The rules of every mapper: a target without a source and a conversion that nobody wrote down are compile errors. */
@MapperConfig(
        componentModel = MappingConstants.ComponentModel.SPRING,
        injectionStrategy = InjectionStrategy.CONSTRUCTOR,
        unmappedTargetPolicy = ReportingPolicy.ERROR,
        typeConversionPolicy = ReportingPolicy.ERROR,
        mappingControl = MappingRules.OnlyWrittenConversions.class)
public interface MappingRules {

    /** Without this, MapStruct would turn 1000 cents into 1000 dollars, because both are numbers. */
    @MappingControl(MappingControl.Use.DIRECT)
    @MappingControl(MappingControl.Use.MAPPING_METHOD)
    @interface OnlyWrittenConversions {
    }
}
