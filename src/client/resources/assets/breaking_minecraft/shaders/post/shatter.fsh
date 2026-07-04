#version 330

// Shattered-mirror displacement + glass cracks + see-through holes + falling shards.
//
// InSampler      - the finished frame (world + HUD).
// ControlSampler - the shard map from ShatterControlTexture:
//                    a  = 1 intact, 0 gone/hole, ~0.94 a shard mid-fall.
//                    b  = crack level here (0 / faint / mid / strong).
//                    rg = intact: anchored mirror offset (around 0.5).
//                         falling: g = how far up to fetch this shard's content.
//
// Fallen-out shards (and the gaps a dropping shard leaves behind it) get alpha 0
// so, with the transparent-framebuffer window, the desktop shows straight
// through. A shard that is dropping out has had its whole footprint scattered
// downward in the control map, so here it simply fetches its content from
// straight above - the piece appears to slide down the screen and out.

uniform sampler2D InSampler;
uniform sampler2D ControlSampler;

in vec2 texCoord;

out vec4 fragColor;

// How far, as a fraction of the screen, loosened glass slides (the mirror tear).
const float MAX_OFFSET = 0.06;
// Must match FALL_RANGE in ShatterControlTexture.
const float FALL_RANGE = 1.3;

void main() {
    vec4 control = texture(ControlSampler, texCoord);
    float alpha = control.a;
    float crack = control.b;

    // Fully gone (or unbound): straight see-through hole to the desktop.
    if (alpha < 0.02) {
        fragColor = vec4(0.0, 0.0, 0.0, 0.0);
        return;
    }

    // Crack line: sampled un-displaced so it stays put, drawn by depth.
    if (crack > 0.02) {
        vec3 col = texture(InSampler, texCoord).rgb;
        col = mix(col, vec3(0.80, 0.88, 1.0), smoothstep(0.0, 1.0, crack) * 0.7);
        col = mix(col, vec3(0.04, 0.05, 0.08), smoothstep(0.72, 1.0, crack) * 0.65);
        fragColor = vec4(col, 1.0);
        return;
    }

    // A shard that is dropping out: its content lives straight above (its
    // footprint was slid down), so fetch from there - the piece reads as a
    // solid shard sliding down the screen, with the desktop hole opening above.
    if (alpha < 0.985) {
        vec2 uv = vec2(texCoord.x, texCoord.y + control.g * FALL_RANGE);
        if (uv.y > 1.0) {
            fragColor = vec4(0.0, 0.0, 0.0, 0.0);
            return;
        }
        fragColor = vec4(texture(InSampler, uv).rgb, 1.0);
        return;
    }

    // Intact glass: slide the sample (the broken-mirror tear). The offset is
    // CONSTANT within a shard (the edge/centre hold is baked in per shard), so
    // each shard tears as one piece and the displacement jumps at the crack
    // lines - a real per-shard mirror, not a smooth global stretch.
    vec2 offset = (control.rg - vec2(0.5)) * (2.0 * MAX_OFFSET);
    vec2 uv = texCoord + offset;
    if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) {
        fragColor = vec4(0.0, 0.0, 0.0, 0.0);
        return;
    }
    fragColor = vec4(texture(InSampler, uv).rgb, 1.0);
}
