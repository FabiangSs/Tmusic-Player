#ifndef MPV_WORKSTATION_DSP_ENGINE_H
#define MPV_WORKSTATION_DSP_ENGINE_H

#include <cstddef>

namespace mws {

/**
 * Band filter shapes supported by the parametric EQ. The values are part of the
 * Kotlin <-> C++ contract (DspNative) and must stay stable.
 */
enum class BandType : int {
    Peaking = 0,
    LowShelf = 1,
    HighShelf = 2,
    LowPass = 3,
    HighPass = 4,
};

/** Normalised biquad coefficients (a0 is factored out). */
struct Biquad {
    float b0 = 1.0f;
    float b1 = 0.0f;
    float b2 = 0.0f;
    float a1 = 0.0f;
    float a2 = 0.0f;
};

/** RBJ audio-EQ-cookbook coefficient computation. */
Biquad makeBiquad(BandType type, double sampleRate, double freq, double gainDb, double q);

/** Direct-form-II-transposed single sample processing. */
float biquadProcess(float x, const Biquad& c, float& z1, float& z2);

/** Magnitude of the filter transfer function at `freq`, as a linear gain. */
double biquadMagnitude(const Biquad& c, double sampleRate, double freq);

/**
 * Real-time audio processor. Implementations must be allocation-free inside
 * process() because it runs on the audio thread.
 *
 * Additional processors (convolution, phase/time reconstruction, future neural
 * stages) plug in here without touching the player: see docs/DSP.md.
 */
class Processor {
public:
    virtual ~Processor() = default;

    virtual void prepare(double sampleRate, int channels, int maxFrames = 1024) = 0;

    /** In-place processing of interleaved float frames. */
    virtual void process(float* interleaved, int frames) = 0;

    virtual void reset() = 0;

    virtual const char* name() const = 0;
};

/** Ten-band parametric equaliser, interleaved float, one state per channel. */
class ParametricEq final : public Processor {
public:
    static constexpr int kMaxBands = 16;
    static constexpr int kMaxChannels = 8;

    ParametricEq();

    void prepare(double sampleRate, int channels, int maxFrames = 1024) override;
    void process(float* interleaved, int frames) override;
    void reset() override;
    const char* name() const override { return "parametric-eq"; }

    void setBand(int index, BandType type, double freq, double gainDb, double q);
    void setBandEnabled(int index, bool enabled);
    void setPreampDb(double db);
    void configureDefaultBands();

    int bandCount() const { return bandsUsed_; }
    double sampleRate() const { return sampleRate_; }
    int channelCount() const { return channels_; }
    double preampDb() const { return preampDb_; }
    BandType bandType(int index) const;
    double bandFreq(int index) const;
    double bandGain(int index) const;
    double bandQ(int index) const;
    bool bandEnabled(int index) const;

    /** Combined magnitude response of the whole chain at `freq`, in dB. */
    double responseDb(double freq) const;

private:
    struct Band {
        BandType type = BandType::Peaking;
        double freq = 1000.0;
        double gainDb = 0.0;
        double q = 1.0;
        bool enabled = false;
        Biquad coeffs{};
        float z1[kMaxChannels]{};
        float z2[kMaxChannels]{};
    };

    void recompute(int index);

    double sampleRate_ = 48000.0;
    int channels_ = 2;
    double preampDb_ = 0.0;
    float preampLin_ = 1.0f;
    int bandsUsed_ = 0;
    Band bands_[kMaxBands]{};
};

} // namespace mws

#endif // MPV_WORKSTATION_DSP_ENGINE_H
