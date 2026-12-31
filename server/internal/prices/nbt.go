package prices

import (
	"bytes"
	"compress/gzip"
	"encoding/base64"
	"encoding/binary"
	"errors"
	"io"
	"math"
)

// Tags of the NBT format of Minecraft.
const (
	tagEnd = iota
	tagByte
	tagShort
	tagInt
	tagLong
	tagFloat
	tagDouble
	tagBytes
	tagString
	tagList
	tagCompound
	tagInts
	tagLongs
)

const (
	mostNbt  = 4 << 20 // bytes of one item after gzip
	deepest  = 64
	smallest = 2 // bytes that even an empty root takes
)

var errNbt = errors.New("not NBT")

type compound = map[string]any

// unpack reads the item_bytes of an auction: base64, gzip, NBT.
func unpack(text string) (compound, error) {
	zipped, err := base64.StdEncoding.DecodeString(text)
	if err != nil {
		return nil, err
	}
	in, err := gzip.NewReader(bytes.NewReader(zipped))
	if err != nil {
		return nil, err
	}
	raw, err := io.ReadAll(io.LimitReader(in, mostNbt))
	if err != nil {
		return nil, err
	}
	r := &reader{left: raw}
	if len(raw) < smallest || r.number(1) != tagCompound {
		return nil, errNbt
	}
	r.text()
	root, ok := r.value(tagCompound, 0).(compound)
	if r.bad || !ok {
		return nil, errNbt
	}
	return root, nil
}

// reader turns bad at the first mistake and gives zeros from then on, so only the end must look at it.
type reader struct {
	left []byte
	bad  bool
}

func (r *reader) take(n int) []byte {
	if r.bad || n < 0 || n > len(r.left) {
		r.bad = true
		return nil
	}
	out := r.left[:n]
	r.left = r.left[n:]
	return out
}

// number reads a signed number of 1, 2, 4 or 8 bytes.
func (r *reader) number(size int) int64 {
	b := r.take(size)
	if b == nil {
		return 0
	}
	switch size {
	case 1:
		return int64(int8(b[0]))
	case 2:
		return int64(int16(binary.BigEndian.Uint16(b)))
	case 4:
		return int64(int32(binary.BigEndian.Uint32(b)))
	}
	return int64(binary.BigEndian.Uint64(b))
}

func (r *reader) text() string { return string(r.take(int(uint16(r.number(2))))) }

func (r *reader) value(tag int64, depth int) any {
	if r.bad || depth > deepest {
		r.bad = true
		return nil
	}
	switch tag {
	case tagByte:
		return r.number(1)
	case tagShort:
		return r.number(2)
	case tagInt:
		return r.number(4)
	case tagLong:
		return r.number(8)
	case tagFloat:
		return float64(math.Float32frombits(uint32(r.number(4))))
	case tagDouble:
		return math.Float64frombits(uint64(r.number(8)))
	case tagString:
		return r.text()
	case tagBytes:
		return r.take(int(r.number(4)))
	case tagInts:
		return r.take(int(r.number(4)) * 4)
	case tagLongs:
		return r.take(int(r.number(4)) * 8)
	case tagList:
		kind, count := r.number(1), r.number(4)
		var out []any
		// A list of nothing has a length but no bytes; only an empty one is real.
		for i := int64(0); i < count && !r.bad && kind != tagEnd; i++ {
			out = append(out, r.value(kind, depth+1))
		}
		return out
	case tagCompound:
		out := compound{}
		for {
			kind := r.number(1)
			if r.bad || kind == tagEnd {
				return out
			}
			name := r.text()
			out[name] = r.value(kind, depth+1)
		}
	}
	r.bad = true
	return nil
}
