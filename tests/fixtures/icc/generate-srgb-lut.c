#include "lcms2.h"
#include <stdio.h>
static cmsInt32Number sample(const cmsUInt16Number in[], cmsUInt16Number out[], void *ctx) {
    cmsDoTransform((cmsHTRANSFORM)ctx, in, out, 1);
    return 1;
}
int main(int argc, char **argv) {
    if (argc != 2) { fprintf(stderr, "usage: %s output.icc\n", argv[0]); return 2; }
    cmsHPROFILE srgb = cmsCreate_sRGBProfile();
    cmsHPROFILE xyz = cmsCreateXYZProfile();
    cmsHTRANSFORM transform = cmsCreateTransform(srgb, TYPE_RGB_16, xyz, TYPE_XYZ_16, INTENT_RELATIVE_COLORIMETRIC, cmsFLAGS_NOOPTIMIZE);
    cmsPipeline *pipe = cmsPipelineAlloc(NULL, 3, 3);
    cmsStage *clut = cmsStageAllocCLut16bit(NULL, 33, 3, 3, NULL);
    if (!srgb || !xyz || !transform || !pipe || !clut || !cmsStageSampleCLut16bit(clut, sample, transform, 0) || !cmsPipelineInsertStage(pipe, cmsAT_END, clut)) return 1;
    cmsSetProfileVersion(srgb, 2.1);
    if (!cmsWriteTag(srgb, cmsSigAToB0Tag, pipe) || !cmsSaveProfileToFile(srgb, argv[1])) return 2;
    cmsPipelineFree(pipe);
    cmsDeleteTransform(transform);
    cmsCloseProfile(xyz);
    cmsCloseProfile(srgb);
    return 0;
}
