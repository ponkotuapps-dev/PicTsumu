#!/usr/bin/env python3
"""Generate Little CMS float CLUT expected values; no network or headers required."""
import ctypes as c
import json
from pathlib import Path

lib = c.CDLL('liblcms2.so.2')
ptr, uint, fp = c.c_void_p, c.c_uint32, c.POINTER(c.c_float)
lib.cmsGetEncodedCMMversion.restype = uint
lib.cmsPipelineAlloc.argtypes = [ptr, uint, uint]
lib.cmsPipelineAlloc.restype = ptr
lib.cmsPipelineFree.argtypes = [ptr]
lib.cmsStageAllocCLutFloat.argtypes = [ptr, uint, uint, uint, fp]
lib.cmsStageAllocCLutFloat.restype = ptr
lib.cmsPipelineInsertStage.argtypes = [ptr, c.c_int, ptr]
lib.cmsPipelineInsertStage.restype = c.c_int
lib.cmsPipelineEvalFloat.argtypes = [fp, fp, ptr]

cases = []
for dim in (1, 2, 3, 4, 5, 8, 12, 15):
    values = (c.c_float * ((1 << dim) * 3))(*(((i * 37 + 13) % 101) / 100 for i in range((1 << dim) * 3)))
    pipeline = lib.cmsPipelineAlloc(None, dim, 3)
    if not pipeline: raise RuntimeError(f'pipeline allocation failed: {dim}')
    try:
        stage = lib.cmsStageAllocCLutFloat(None, 2, dim, 3, values)
        if not stage or not lib.cmsPipelineInsertStage(pipeline, 1, stage):
            raise RuntimeError(f'CLUT stage failed: {dim}')
        for sample in range(4):
            input_values = [((i * 37 + sample * 23 + 11) % 101) / 100 for i in range(dim)]
            if sample == 1: input_values[0] = 0.0
            if sample == 2: input_values[-1] = 1.0
            if sample == 3: input_values[0], input_values[-1] = -0.2, 1.2
            inputs = (c.c_float * dim)(*input_values)
            outputs = (c.c_float * 3)()
            lib.cmsPipelineEvalFloat(inputs, outputs, pipeline)
            cases.append({'dimensions': dim, 'input': list(inputs), 'expected': list(outputs)})
    finally:
        lib.cmsPipelineFree(pipeline)
output = {'lcms_version': lib.cmsGetEncodedCMMversion(), 'cases': cases}
Path(__file__).with_name('clut-lcms-oracle.json').write_text(json.dumps(output, indent=2) + '\n')
print(f"Little CMS {output['lcms_version']}: generated {len(cases)} cases")
