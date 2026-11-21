/* Generate an sRGB profile with sampled ICC v4 D2B transforms. */
#include <lcms2.h>
#include <stdio.h>
#include <string.h>

static void report(cmsContext context, cmsUInt32Number code, const char *text) {
    (void)context;
    fprintf(stderr, "Little CMS error %u: %s\n", code, text);
}

static cmsInt32Number sample(const cmsFloat32Number in[], cmsFloat32Number out[], void *context) {
    cmsDoTransform((cmsHTRANSFORM)context, in, out, 1);
    return 1;
}

int main(int argc, char **argv) {
    if (argc != 2 && (argc != 3 || strcmp(argv[2], "--matrix"))) {
        fprintf(stderr, "usage: %s output.icc [--matrix]\n", argv[0]); return 2;
    }
    cmsSetLogErrorHandler(report);
    cmsHPROFILE srgb = cmsCreate_sRGBProfile();
    if (!srgb) return 1;
    cmsHPROFILE xyz = cmsCreateXYZProfile();
    cmsHTRANSFORM transform = cmsCreateTransform(srgb, TYPE_RGB_FLT, xyz, TYPE_XYZ_FLT,
                                                  INTENT_RELATIVE_COLORIMETRIC, cmsFLAGS_NOOPTIMIZE);
    cmsPipeline *pipe = cmsPipelineAlloc(NULL, 3, 3);
    cmsStage *clut = cmsStageAllocCLutFloat(NULL, 17, 3, 3, NULL);
    if (!xyz || !transform || !pipe || !clut || !cmsStageSampleCLutFloat(clut, sample, transform, 0) ||
        !cmsPipelineInsertStage(pipe, cmsAT_END, clut)) return 1;
    if (argc == 3) {
        const double identity[9] = {1, 0, 0, 0, 1, 0, 0, 0, 1};
        cmsStage *matrix = cmsStageAllocMatrix(NULL, 3, 3, identity, NULL);
        if (!matrix || !cmsPipelineInsertStage(pipe, cmsAT_END, matrix)) return 1;
    }
    cmsSetProfileVersion(srgb, 4.4);
    if (!cmsWriteTag(srgb, cmsSigDToB0Tag, pipe) || !cmsWriteTag(srgb, cmsSigDToB1Tag, pipe) ||
        !cmsWriteTag(srgb, cmsSigDToB2Tag, pipe) || !cmsSaveProfileToFile(srgb, argv[1])) return 1;
    cmsPipelineFree(pipe);
    cmsDeleteTransform(transform);
    cmsCloseProfile(xyz);
    cmsCloseProfile(srgb);
    return 0;
}
