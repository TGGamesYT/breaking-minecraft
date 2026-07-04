#version 330

// Alpha-seal fragment shader.
//
// Used by AlphaSealRenderer to force the whole frame opaque while the pane is
// still clear. The pipeline writes ONLY the alpha channel (ColorTargetState
// WRITE_ALPHA), so the RGB this outputs is ignored - all that matters is alpha,
// which we hard-set to 1. There are no uniforms and no texture: this can only
// ever raise alpha to 1, never black anything out.

out vec4 fragColor;

void main() {
    fragColor = vec4(0.0, 0.0, 0.0, 1.0);
}
