#include "dsp_engine.h"

#include <cmath>

namespace mws {
namespace {

constexpr double kPi = 3.14159265358979323846;

inline double clamp(double v, double lo, double hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

} // namespace

Biquad makeBiquad(BandType type, double sampleRate, double freq, double gainDb, double q) {
    Biquad out;
    if (sampleRate <= 0.0 || freq <= 0.0) {
        return out;
    }
    // Keep the filter below Nyquist; RBJ formulae degenerate at the edge.
    const double nyquist = sampleRate * 0.5;
    const double f = clamp(freq, 5.0, nyquist * 0.99);
    const double qq = clamp(q, 0.05, 30.0);
    const double A = std::pow(10.0, gainDb / 40.0);
    const double w0 = 2.0 * kPi * f / sampleRate;
    const double cosw = std::cos(w0);
    const double sinw = std::sin(w0);
    const double sqrtA = std::sqrt(A);

    double b0 = 1.0, b1 = 0.0, b2 = 0.0, a0 = 1.0, a1 = 0.0, a2 = 0.0;

    switch (type) {
        case BandType::Peaking: {
            const double alpha = sinw / (2.0 * qq);
            b0 = 1.0 + alpha * A;
            b1 = -2.0 * cosw;
            b2 = 1.0 - alpha * A;
            a0 = 1.0 + alpha / A;
            a1 = -2.0 * cosw;
            a2 = 1.0 - alpha / A;
            break;
        }
        case BandType::LowShelf: {
            // Shelving filters use a slope parameter; S = 1 (maximum steepness
            // without ripple), Q is not used for shelves.
            const double alpha = sinw * 0.5 * std::sqrt((A + 1.0 / A) * (1.0 / 1.0 - 1.0) + 2.0);
            b0 = A * ((A + 1.0) - (A - 1.0) * cosw + 2.0 * sqrtA * alpha);
            b1 = 2.0 * A * ((A - 1.0) - (A + 1.0) * cosw);
            b2 = A * ((A + 1.0) - (A - 1.0) * cosw - 2.0 * sqrtA * alpha);
            a0 = (A + 1.0) + (A - 1.0) * cosw + 2.0 * sqrtA * alpha;
            a1 = -2.0 * ((A - 1.0) + (A + 1.0) * cosw);
            a2 = (A + 1.0) + (A - 1.0) * cosw - 2.0 * sqrtA * alpha;
            break;
        }
        case BandType::HighShelf: {
            const double alpha = sinw * 0.5 * std::sqrt((A + 1.0 / A) * (1.0 / 1.0 - 1.0) + 2.0);
            b0 = A * ((A + 1.0) + (A - 1.0) * cosw + 2.0 * sqrtA * alpha);
            b1 = -2.0 * A * ((A - 1.0) + (A + 1.0) * cosw);
            b2 = A * ((A + 1.0) + (A - 1.0) * cosw - 2.0 * sqrtA * alpha);
            a0 = (A + 1.0) - (A - 1.0) * cosw + 2.0 * sqrtA * alpha;
            a1 = 2.0 * ((A - 1.0) - (A + 1.0) * cosw);
            a2 = (A + 1.0) - (A - 1.0) * cosw - 2.0 * sqrtA * alpha;
            break;
        }
        case BandType::LowPass: {
            const double alpha = sinw / (2.0 * qq);
            b0 = (1.0 - cosw) * 0.5;
            b1 = 1.0 - cosw;
            b2 = (1.0 - cosw) * 0.5;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosw;
            a2 = 1.0 - alpha;
            break;
        }
        case BandType::HighPass: {
            const double alpha = sinw / (2.0 * qq);
            b0 = (1.0 + cosw) * 0.5;
            b1 = -(1.0 + cosw);
            b2 = (1.0 + cosw) * 0.5;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosw;
            a2 = 1.0 - alpha;
            break;
        }
    }

    if (std::fabs(a0) < 1e-12) {
        return out;
    }
    out.b0 = static_cast<float>(b0 / a0);
    out.b1 = static_cast<float>(b1 / a0);
    out.b2 = static_cast<float>(b2 / a0);
    out.a1 = static_cast<float>(a1 / a0);
    out.a2 = static_cast<float>(a2 / a0);
    return out;
}

float biquadProcess(float x, const Biquad& c, float& z1, float& z2) {
    const float y = c.b0 * x + z1;
    z1 = c.b1 * x - c.a1 * y + z2;
    z2 = c.b2 * x - c.a2 * y;
    return y;
}

double biquadMagnitude(const Biquad& c, double sampleRate, double freq) {
    if (sampleRate <= 0.0) {
        return 1.0;
    }
    const double w = 2.0 * kPi * freq / sampleRate;
    const double cos1 = std::cos(w);
    const double sin1 = std::sin(w);
    const double cos2 = std::cos(2.0 * w);
    const double sin2 = std::sin(2.0 * w);

    const double numRe = c.b0 + c.b1 * cos1 + c.b2 * cos2;
    const double numIm = -(c.b1 * sin1 + c.b2 * sin2);
    const double denRe = 1.0 + c.a1 * cos1 + c.a2 * cos2;
    const double denIm = -(c.a1 * sin1 + c.a2 * sin2);

    const double num = std::sqrt(numRe * numRe + numIm * numIm);
    const double den = std::sqrt(denRe * denRe + denIm * denIm);
    if (den < 1e-12) {
        return 1.0;
    }
    return num / den;
}

ParametricEq::ParametricEq() {
    configureDefaultBands();
}

void ParametricEq::configureDefaultBands() {
    // ISO octave centres; flat (0 dB) until the user moves a band.
    static const double kFreqs[10] = {31.25, 62.5, 125.0, 250.0, 500.0,
                                      1000.0, 2000.0, 4000.0, 8000.0, 16000.0};
    bandsUsed_ = 10;
    for (int i = 0; i < bandsUsed_; ++i) {
        bands_[i].type = (i == 0) ? BandType::LowShelf
                                 : ((i == bandsUsed_ - 1) ? BandType::HighShelf : BandType::Peaking);
        bands_[i].freq = kFreqs[i];
        bands_[i].gainDb = 0.0;
        bands_[i].q = 1.41;
        bands_[i].enabled = true;
        recompute(i);
    }
    reset();
}

void ParametricEq::prepare(double sampleRate, int channels, int /*maxFrames*/) {
    sampleRate_ = sampleRate > 0.0 ? sampleRate : 48000.0;
    channels_ = channels < 1 ? 1 : (channels > kMaxChannels ? kMaxChannels : channels);
    for (int i = 0; i < bandsUsed_; ++i) {
        recompute(i);
    }
    reset();
}

void ParametricEq::reset() {
    for (int i = 0; i < bandsUsed_; ++i) {
        for (int ch = 0; ch < kMaxChannels; ++ch) {
            bands_[i].z1[ch] = 0.0f;
            bands_[i].z2[ch] = 0.0f;
        }
    }
}

void ParametricEq::recompute(int index) {
    if (index < 0 || index >= kMaxBands) {
        return;
    }
    const Band& b = bands_[index];
    bands_[index].coeffs = makeBiquad(b.type, sampleRate_, b.freq, b.gainDb, b.q);
}

void ParametricEq::process(float* interleaved, int frames) {
    if (interleaved == nullptr || frames <= 0) {
        return;
    }
    for (int frame = 0; frame < frames; ++frame) {
        float* f = interleaved + static_cast<size_t>(frame) * channels_;
        for (int ch = 0; ch < channels_; ++ch) {
            float s = f[ch] * preampLin_;
            for (int i = 0; i < bandsUsed_; ++i) {
                Band& band = bands_[i];
                if (!band.enabled) {
                    continue;
                }
                s = biquadProcess(s, band.coeffs, band.z1[ch], band.z2[ch]);
            }
            f[ch] = s;
        }
    }
}

void ParametricEq::setBand(int index, BandType type, double freq, double gainDb, double q) {
    if (index < 0 || index >= kMaxBands) {
        return;
    }
    if (index >= bandsUsed_) {
        bandsUsed_ = index + 1;
    }
    bands_[index].type = type;
    bands_[index].freq = clamp(freq, 10.0, sampleRate_ * 0.49);
    bands_[index].gainDb = clamp(gainDb, -24.0, 24.0);
    bands_[index].q = clamp(q, 0.1, 20.0);
    bands_[index].enabled = true;
    recompute(index);
}

void ParametricEq::setBandEnabled(int index, bool enabled) {
    if (index < 0 || index >= bandsUsed_) {
        return;
    }
    bands_[index].enabled = enabled;
}

void ParametricEq::setPreampDb(double db) {
    preampDb_ = clamp(db, -24.0, 24.0);
    preampLin_ = static_cast<float>(std::pow(10.0, preampDb_ / 20.0));
}

BandType ParametricEq::bandType(int index) const {
    return (index >= 0 && index < bandsUsed_) ? bands_[index].type : BandType::Peaking;
}

double ParametricEq::bandFreq(int index) const {
    return (index >= 0 && index < bandsUsed_) ? bands_[index].freq : 0.0;
}

double ParametricEq::bandGain(int index) const {
    return (index >= 0 && index < bandsUsed_) ? bands_[index].gainDb : 0.0;
}

double ParametricEq::bandQ(int index) const {
    return (index >= 0 && index < bandsUsed_) ? bands_[index].q : 0.0;
}

bool ParametricEq::bandEnabled(int index) const {
    return (index >= 0 && index < bandsUsed_) ? bands_[index].enabled : false;
}

double ParametricEq::responseDb(double freq) const {
    double magnitude = 1.0;
    for (int i = 0; i < bandsUsed_; ++i) {
        if (!bands_[i].enabled) {
            continue;
        }
        magnitude *= biquadMagnitude(bands_[i].coeffs, sampleRate_, freq);
    }
    magnitude *= std::pow(10.0, preampDb_ / 20.0);
    if (magnitude <= 1e-9) {
        return -180.0;
    }
    const double db = 20.0 * std::log10(magnitude);
    return db < -180.0 ? -180.0 : (db > 24.0 ? 24.0 : db);
}

} // namespace mws
